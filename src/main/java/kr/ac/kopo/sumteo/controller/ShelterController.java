package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import kr.ac.kopo.sumteo.constant.ShelterType;
import kr.ac.kopo.sumteo.dto.shelter.ParseScheduleRequestDto;
import kr.ac.kopo.sumteo.service.ShelterService;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "쉼터 (Shelter)", description = "쉼터 조회 · 비고 해석 — API 명세서 23~25")
@RestController
@RequiredArgsConstructor
@RequestMapping("/shelters")
public class ShelterController {

    private final ShelterService shelterService;

    @Operation(summary = "쉼터 목록", description = "regionId · type(HEAT·COLD) · q(이름·주소) 로 거릅니다. 최근 300곳")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: [ { shelterId, shelterName, address, … } ]")})
    @GetMapping
    public ResponseEntity<?> findAllShelter(@RequestParam(required = false) Long regionId,
                                            @RequestParam(required = false) ShelterType type,
                                            @RequestParam(required = false) String q) {
        return ResponseUtil.SUCCESS(shelterService.findAllShelter(regionId, type, q));
    }

    @Operation(summary = "쉼터 상세", description = "쉼터 + 지금 쓰는 시간표 + 근거 원문")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: 쉼터 상세"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_SHELTER")
    })
    @GetMapping("/{shelterId}")
    public ResponseEntity<?> findOne(@PathVariable Long shelterId) {
        return ResponseUtil.SUCCESS(shelterService.findOne(shelterId));
    }

    @Operation(summary = "비고 해석 (ADMIN · LLM②)", description = "비고에서 '특보 시 연장' 시각을 읽어 시간표에 넣습니다. 규칙 먼저, 못 읽으면 LLM②")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { applied, scheduleId, remark, condition, extendedClosesAt, origin, llmExecutionId, hint }"),
            @ApiResponse(responseCode = "400", description = "NO_REMARK_TO_PARSE"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_SHELTER")
    })
    @PostMapping("/{shelterId}/schedule/parse")
    public ResponseEntity<?> parseSchedule(@PathVariable Long shelterId, @RequestBody(required = false) ParseScheduleRequestDto request) {
        return ResponseUtil.SUCCESS(shelterService.parseSchedule(shelterId, request));
    }
}
