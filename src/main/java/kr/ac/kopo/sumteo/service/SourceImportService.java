package kr.ac.kopo.sumteo.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import kr.ac.kopo.sumteo.client.PublicDataClient;
import kr.ac.kopo.sumteo.constant.ShelterType;
import kr.ac.kopo.sumteo.domain.Region;
import kr.ac.kopo.sumteo.dto.source.FetchSourceRequestDto;
import kr.ac.kopo.sumteo.dto.source.FetchSourceResponseDto;
import kr.ac.kopo.sumteo.dto.source.ImportSourceRequestDto;
import kr.ac.kopo.sumteo.dto.source.ImportSourceResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.SourceException;
import kr.ac.kopo.sumteo.repository.RegionRepository;
import kr.ac.kopo.sumteo.service.SourceRecordService.LoadResult;
import kr.ac.kopo.sumteo.service.SourceRecordService.RawRow;
import kr.ac.kopo.sumteo.util.ParseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 쉼터 데이터가 들어와서 쉼터 표에 올라가기까지의 "순서" (F1 → F2 → F3 → F4).
 *
 *   파일 올리기(API 20) ─┐
 *   소켓(9090 포트)      ─┼─▶ importRows()   ← 입구가 달라도 "열 이름 → 값" 줄 목록으로 바꿔 여기서 하나로 모인다
 *   공공 API(API 15·16)  ─┘
 *        ① 열 이름 정하기   SourceRecordService.resolveHeaders   (파일당 한 번)
 *        ② 줄마다 처리      SourceRecordService.loadOne          (원문 저장 → 검사 → 쉼터·시간표)
 *
 * ★ 이 클래스에는 @Transactional 을 붙이지 않는다 (GuidanceFlowService 와 같은 이유).
 *   줄마다 트랜잭션이 따로라서, 한 줄이 틀려도 그 줄만 사유와 함께 빠지고 나머지는 그대로 들어간다.
 */
@Service
@RequiredArgsConstructor
public class SourceImportService {

    private final SourceRecordService sourceRecordService;
    private final RegionRepository regionRepository;
    private final PublicDataClient publicDataClient;
    private final ObjectMapper objectMapper;

    @Value("${sumteo.llm.remark-limit}")
    private int remarkLimit;

    /** API 20 */
    public ImportSourceResponseDto importCsv(ImportSourceRequestDto request) {
        return importCsv(request.sourceName(), request.datasetCode(), request.shelterType(), request.csv());
    }

    /** CSV 글자 전체 → 줄 목록. 첫 줄이 열 이름이다 (파일 올리기 · 소켓 수신이 같이 쓴다) */
    public ImportSourceResponseDto importCsv(String sourceName, String datasetCode, ShelterType shelterType, String csv) {
        List<String> lines = new ArrayList<>(Arrays.asList(csv.replace("\r", "").split("\n")));
        lines.removeIf(String::isBlank);
        if (lines.size() < 2) {
            throw new SourceException(ErrorCode.INVALID_CSV);
        }
        List<String> header = ParseUtil.splitCsv(lines.get(0).replace("﻿", ""));   // 엑셀이 맨 앞에 붙이는 BOM 글자 제거
        List<RawRow> rows = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            List<String> cells = ParseUtil.splitCsv(lines.get(i));
            Map<String, String> row = new LinkedHashMap<>();
            for (int j = 0; j < header.size(); j++) {
                row.put(header.get(j).trim(), j < cells.size() ? cells.get(j).trim() : null);
            }
            rows.add(new RawRow(row, lines.get(i), cells.size() == header.size()));
        }
        return importRows(sourceName, datasetCode, shelterType, rows);
    }

    /** API 15·16: 공공데이터포털에서 바로 수집 */
    public FetchSourceResponseDto fetchPublic(FetchSourceRequestDto request) {
        boolean heat = request.dataset().equals("heat");
        int page = request.page() == null ? 1 : request.page();
        int rowCount = request.rows() == null ? 500 : request.rows();
        PublicDataClient.Fetched fetched = heat ? publicDataClient.heatShelters(page, rowCount) : publicDataClient.coldShelters(page, rowCount);

        List<RawRow> rows = new ArrayList<>();
        for (Map<String, Object> item : fetched.items()) {   // 값을 전부 글자로 바꿔 CSV 와 같은 모양으로
            Map<String, String> row = new LinkedHashMap<>();
            item.forEach((key, value) -> row.put(key, value == null ? null : String.valueOf(value)));
            rows.add(new RawRow(row, toJson(item), true));
        }
        ImportSourceResponseDto summary = heat
                ? importRows("DATA_GO_KR", "15013199", ShelterType.HEAT, rows)
                : importRows("MOIS", "15139703", ShelterType.COLD, rows);
        return new FetchSourceResponseDto(fetched.items().size(), summary);
    }

    private ImportSourceResponseDto importRows(String sourceName, String datasetCode, ShelterType shelterType, List<RawRow> rows) {
        String batchId = "B" + System.currentTimeMillis();
        List<String> unmapped = new ArrayList<>();
        if (rows.isEmpty()) {
            return new ImportSourceResponseDto(batchId, 0, 0, 0, 0, 0, 0, unmapped);
        }

        // ① 열 이름 → 표준 필드. 파일 1개에 한 번만 정하고 모든 줄에 쓴다
        Map<String, String> headerMap = sourceRecordService.resolveHeaders(sourceName, datasetCode, rows, unmapped);
        Map<String, Long> regionIdByName = new LinkedHashMap<>();
        for (Region district : regionRepository.findByParentIsNotNull()) {
            regionIdByName.put(district.getRegionName(), district.getRegionId());
        }

        // ② 줄마다 처리
        int ok = 0, review = 0, rejected = 0, unchanged = 0;
        Set<String> keysInThisBatch = new HashSet<>();
        LlmService.Quota remarkQuota = new LlmService.Quota(remarkLimit);   // LLM② 는 이번 수집에서 이 횟수까지만
        for (RawRow row : rows) {
            LoadResult result = sourceRecordService.loadOne(batchId, sourceName, datasetCode, shelterType, row, headerMap, regionIdByName, keysInThisBatch, remarkQuota);
            switch (result) {
                case OK -> ok++;
                case REVIEW -> review++;
                case REJECTED -> rejected++;
                case UNCHANGED -> unchanged++;
            }
        }
        return new ImportSourceResponseDto(batchId, rows.size(), ok, review, rejected, unchanged, remarkQuota.getSkipped(), unmapped);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
