package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import kr.ac.kopo.sumteo.constant.ShelterType;
import kr.ac.kopo.sumteo.dto.shelter.ParseScheduleRequestDto;
import kr.ac.kopo.sumteo.service.RemarkRefreshService;
import kr.ac.kopo.sumteo.service.ShelterService;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "쉼터 (Shelter)", description = "쉼터 조회 · 비고 해석 — API 명세서 23~25 + 쉼터 수 · 지도용 위치 · 비고 전체 다시 읽기(제출 뒤 추가)")
@RestController
@RequiredArgsConstructor
@RequestMapping("/shelters")
public class ShelterController {

    private final ShelterService shelterService;
    private final RemarkRefreshService remarkRefreshService;

    @Operation(summary = "쉼터 목록", description = "regionId · type(HEAT·COLD) · q(이름·주소) 로 거르고 sort 로 정렬합니다 (region 지역순 · hours 운영시간 확인된 곳 먼저 · capacity 수용 인원 많은 순 · 없으면 최근 등록순). page(1부터)를 주면 한 쪽에 100곳씩, 안 주면 앞에서 300곳. closure=true 면 비고에 휴관·미운영이 적힌 곳만(줄마다 closureNote)")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: [ { shelterId, shelterName, address, … } ]")})
    @GetMapping
    public ResponseEntity<?> findAllShelter(@RequestParam(required = false) Long regionId,
                                            @RequestParam(required = false) ShelterType type,
                                            @RequestParam(required = false) String q,
                                            @RequestParam(required = false) String sort,
                                            @RequestParam(required = false) Integer page,
                                            @RequestParam(defaultValue = "false") boolean closure) {
        return ResponseUtil.SUCCESS(shelterService.findAllShelter(regionId, type, q, sort, page, closure));
    }

    @Operation(summary = "쉼터 수 (쪽 넘김용)", description = "목록과 같은 조건(regionId · type · q · closure)에 맞는 쉼터 수와 한 쪽의 크기")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: { total, size }")})
    @GetMapping("/count")
    public ResponseEntity<?> countShelter(@RequestParam(required = false) Long regionId,
                                          @RequestParam(required = false) ShelterType type,
                                          @RequestParam(required = false) String q,
                                          @RequestParam(defaultValue = "false") boolean closure) {
        return ResponseUtil.SUCCESS(shelterService.countShelter(regionId, type, q, closure));
    }

    @Operation(summary = "쉼터 위치 (지도용)", description = "쓰고 있는 쉼터 전부의 좌표와 추천 반경(radiusM). 관리자 지도에서 안내가 닿지 않는 빈 곳을 찾는 데 씁니다. type(HEAT·COLD) 로 거릅니다")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: { radiusM, points: [ { shelterId, shelterName, regionName, latitude, longitude, shelterType, hoursStatus, eligibilityCode, coordinateStatus, recommendable } ] }")})
    @GetMapping("/points")
    public ResponseEntity<?> findPoints(@RequestParam(required = false) ShelterType type) {
        return ResponseUtil.SUCCESS(shelterService.findPoints(type));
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

    @Operation(summary = "비고 전체 다시 읽기 (ADMIN)", description = "이미 들어온 쉼터의 비고를 다시 읽어 '특보 시 연장' 시각과 휴관·미운영을 맞춥니다. 규칙으로 읽히는 문장은 전부, 못 읽는 문장은 LLM② 를 10번까지만 부릅니다 (같은 문장은 한 번만). 매일 수집 뒤에도 자동으로 돕니다")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: { checked, byRule, byLlm, waiting, llmCalls, held, closedDays }")})
    @PostMapping("/schedule/refresh")
    public ResponseEntity<?> refreshSchedules() {
        return ResponseUtil.SUCCESS(remarkRefreshService.refresh(10));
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
