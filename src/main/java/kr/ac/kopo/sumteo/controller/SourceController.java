package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.constant.ValidationStatus;
import kr.ac.kopo.sumteo.dto.source.CreateHeaderMapRequestDto;
import kr.ac.kopo.sumteo.dto.source.FetchSourceRequestDto;
import kr.ac.kopo.sumteo.dto.source.ImportSourceRequestDto;
import kr.ac.kopo.sumteo.service.SourceImportService;
import kr.ac.kopo.sumteo.service.SourceRecordService;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "데이터 수집 (Source)", description = "원문 수집 · 검사 · 열 이름 연결 (ADMIN) — API 명세서 15·16·20~22")
@RestController
@RequiredArgsConstructor
@RequestMapping("/sources")
public class SourceController {

    private final SourceImportService sourceImportService;
    private final SourceRecordService sourceRecordService;

    @Operation(summary = "CSV 올리기 (ADMIN)", description = "원문 보관(F1) → 열 이름 연결(F2) → 검사(F3) → 비고 해석(F4) → 쉼터 반영")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { batchId, total, ok, review, rejected, unchanged, unmappedHeaders }"),
            @ApiResponse(responseCode = "400", description = "INVALID_REQUEST · INVALID_CSV"),
            @ApiResponse(responseCode = "403", description = "PERMISSION_DENIED")
    })
    @PostMapping("/import")
    public ResponseEntity<?> importSource(@Valid @RequestBody ImportSourceRequestDto request) {
        return ResponseUtil.SUCCESS(sourceImportService.importCsv(request));
    }

    @Operation(summary = "공공 API 에서 쉼터 수집 (ADMIN)", description = "재난안전데이터공유플랫폼에서 받아 인천 것만 씁니다. dataset: heat(무더위쉼터 DSSP-IF-10942) · cold(한파쉼터 DSSP-IF-10804). 인증키가 설정돼 있어야 합니다. 매일 04:30 에도 자동으로 돕니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { fetched, summary }"),
            @ApiResponse(responseCode = "503", description = "PUBLIC_DATA_UNAVAILABLE (인증키 없음 · 호출 실패)")
    })
    @PostMapping("/fetch")
    public ResponseEntity<?> fetchSource(@Valid @RequestBody FetchSourceRequestDto request) {
        return ResponseUtil.SUCCESS(sourceImportService.fetchPublic(request));
    }

    @Operation(summary = "쉼터 수집 현황 (ADMIN)", description = "자동 수집 시각과, 무더위쉼터 · 한파쉼터를 마지막으로 받은 때 · 결과 (서버를 켠 뒤 받은 적이 없으면 null)")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: { schedule, heat: { at, automatic, fetched, ok, review, rejected, unchanged }, cold: { … } }")})
    @GetMapping("/fetch-status")
    public ResponseEntity<?> findFetchStatus() {
        return ResponseUtil.SUCCESS(sourceImportService.findFetchStatus());
    }

    @Operation(summary = "원문 기록 조회 (ADMIN)", description = "status(OK·REVIEW·REJECTED) · batchId 로 거릅니다. 최근 것부터 한 쪽에 limit 건(기본 100, 최대 500), page 는 1부터")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: { records: [ … ], counts: [ { validationStatus, cnt } ], page, size, total }")})
    @GetMapping("/records")
    public ResponseEntity<?> findAllSourceRecord(@RequestParam(required = false) ValidationStatus status,
                                                 @RequestParam(required = false) String batchId,
                                                 @RequestParam(required = false) Integer limit,
                                                 @RequestParam(required = false) Integer page) {
        return ResponseUtil.SUCCESS(sourceRecordService.findSourceRecords(status, batchId, limit, page));
    }

    @Operation(summary = "열 이름 연결 (ADMIN · LLM①)", description = "mappedField 를 주면 직접 정하고, 없으면 LLM① 에 묻습니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { mapped, headerMapId, rawHeader, mappedField, origin, llmExecutionId, hint }"),
            @ApiResponse(responseCode = "400", description = "INVALID_STANDARD_FIELD")
    })
    @PostMapping("/header-map")
    public ResponseEntity<?> addHeaderMap(@Valid @RequestBody CreateHeaderMapRequestDto request) {
        return ResponseUtil.SUCCESS(sourceRecordService.saveHeaderMap(request));
    }
}
