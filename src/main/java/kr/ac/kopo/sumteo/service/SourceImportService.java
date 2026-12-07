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
import kr.ac.kopo.sumteo.repository.SourceRecordRepository;
import kr.ac.kopo.sumteo.service.SourceRecordService.LoadResult;
import kr.ac.kopo.sumteo.service.SourceRecordService.RawRow;
import kr.ac.kopo.sumteo.util.ParseUtil;
import kr.ac.kopo.sumteo.dto.source.FindFetchStatusResponseDto;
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
import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;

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
    private final SourceRecordRepository sourceRecordRepository;
    private final RegionRepository regionRepository;
    private final PublicDataClient publicDataClient;
    private final ObjectMapper objectMapper;

    @Value("${sumteo.llm.remark-limit}")
    private int remarkLimit;
    @Value("${sumteo.llm.remark-gap-ms}")
    private long remarkGapMs;
    @Value("${sumteo.public-data.sido}")
    private String sido;
    @Value("${sumteo.public-data.shelter-max-pages}")
    private int shelterMaxPages;
    @Value("${sumteo.public-data.shelter-cron}")
    private String shelterCron;

    /** dataset(heat · cold) → 마지막 수집 결과 */
    private final Map<String, FindFetchStatusResponseDto.Last> lastFetch = new ConcurrentHashMap<>();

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

    /**
     * API 15·16: 재난안전데이터공유플랫폼에서 바로 수집.
     * 이 API 는 전국 자료를 쪽 단위로 준다 (지역으로 거르는 요청 변수가 없다). 그래서 쪽을 넘기며 받아 인천 것만 남긴다.
     *   page 를 주면 그 쪽만, 안 주면 1쪽부터 끝까지(마지막 쪽 = 받은 건수가 한 쪽 크기보다 적은 쪽, 최대 shelter-max-pages 쪽).
     * @return fetched = 인천으로 걸러낸 뒤의 건수
     */
    public FetchSourceResponseDto fetchPublic(FetchSourceRequestDto request) {
        return fetchPublic(request, false);
    }

    /** 스케줄러가 정해진 시각에 부른다 (scheduler/GuidanceScheduler.collectShelters). 받는 방법은 관리자 버튼과 같다 */
    public FetchSourceResponseDto fetchPublicAutomatically(String dataset) {
        return fetchPublic(new FetchSourceRequestDto(dataset, null, null), true);
    }

    /** 마지막으로 받은 때와 결과 (무더위 · 한파 각각). 결과 요약은 기억만 해서 서버를 다시 켜면 비워진다 — 그때는 DB 의 마지막 저장 시각을 보여 준다 */
    public FindFetchStatusResponseDto findFetchStatus() {
        return new FindFetchStatusResponseDto(shelterCron, lastFetch.get("heat"), lastFetch.get("cold"),
                sourceRecordRepository.findLastFetchedAt("SAFETYDATA", "DSSP-IF-10942"), sourceRecordRepository.findLastFetchedAt("SAFETYDATA", "DSSP-IF-10804"));
    }

    private FetchSourceResponseDto fetchPublic(FetchSourceRequestDto request, boolean automatic) {
        boolean heat = request.dataset().equals("heat");
        int rowCount = request.rows() == null ? 1000 : request.rows();
        int firstPage = request.page() == null ? 1 : request.page();
        int lastPage = request.page() == null ? shelterMaxPages : request.page();

        List<RawRow> rows = new ArrayList<>();
        for (int page = firstPage; page <= lastPage; page++) {
            List<Map<String, Object>> items = (heat ? publicDataClient.heatShelters(page, rowCount) : publicDataClient.coldShelters(page, rowCount)).items();
            for (Map<String, Object> item : items) {   // 값을 전부 글자로 바꿔 CSV 와 같은 모양으로
                Map<String, String> row = new LinkedHashMap<>();
                item.forEach((key, value) -> row.put(key, value == null ? null : String.valueOf(value)));
                if (row.values().stream().anyMatch(value -> value != null && value.contains(sido))) {   // 주소 칸에 "인천광역시"가 있는 줄만
                    spreadWeekendHours(row);
                    rows.add(new RawRow(row, toJson(item), true));
                }
            }
            if (items.size() < rowCount) {
                break;   // 마지막 쪽
            }
        }
        ImportSourceResponseDto summary = heat
                ? importRows("SAFETYDATA", "DSSP-IF-10942", ShelterType.HEAT, rows)
                : importRows("SAFETYDATA", "DSSP-IF-10804", ShelterType.COLD, rows);
        if (request.page() == null) {   // 한 쪽만 받아 본 시험 호출은 "마지막 수집"으로 치지 않는다
            lastFetch.put(request.dataset(), new FindFetchStatusResponseDto.Last(LocalDateTime.now(), automatic, rows.size(),
                    summary.ok(), summary.review(), summary.rejected(), summary.unchanged()));
        }
        return new FetchSourceResponseDto(rows.size(), summary);
    }

    /**
     * 무더위쉼터 API 는 주말·공휴일 운영시각을 한 쌍(WKEND_HDAY_OPER_BEGIN_TIME · END_TIME)으로 준다.
     * 우리 표준은 토 · 일 · 공휴일이 따로라서 같은 값을 세 요일에 펼쳐 넣는다. 주말에 운영하지 않는 곳(…WKEND_HDAY_OPN_AT = N)은 넣지 않는다 → 휴무.
     */
    private void spreadWeekendHours(Map<String, String> row) {
        String begin = row.get("WKEND_HDAY_OPER_BEGIN_TIME"), end = row.get("WKEND_HDAY_OPER_END_TIME");
        if (begin == null || end == null || "N".equalsIgnoreCase(row.get("CHCK_MATTER_WKEND_HDAY_OPN_AT"))) {
            return;
        }
        for (String day : List.of("토요일", "일요일", "공휴일")) {
            row.put(day + "운영시작시각", begin);
            row.put(day + "운영종료시각", end);
        }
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
        LlmService.Quota remarkQuota = new LlmService.Quota(remarkLimit, remarkGapMs);   // LLM② 는 이번 수집에서 이 횟수까지만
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
