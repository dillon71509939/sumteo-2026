package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.dto.guidance.FindOneGuidanceCaseResponseDto;
import kr.ac.kopo.sumteo.dto.guidance.GenerateGuidanceCaseRequestDto;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.service.GuidanceCaseService;
import kr.ac.kopo.sumteo.service.GuidanceFlowService;
import kr.ac.kopo.sumteo.service.WalkRouteService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "안내 (GuidanceCase)", description = "부모님별 안내 건 — API 명세서 28~30")
@RestController
@RequiredArgsConstructor
@RequestMapping("/guidance-cases")
public class GuidanceCaseController {

    private final GuidanceCaseService guidanceCaseService;
    private final GuidanceFlowService guidanceFlowService;
    private final WalkRouteService walkRouteService;

    @Operation(summary = "안내 만들기 다시 실행 (ADMIN)", description = "특보를 넣으면 자동으로 실행되지만, 그 뒤에 등록·동의한 부모님이 있으면 다시 돌릴 수 있습니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { createdCaseIds, count }"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_RISK_EVENT")
    })
    @PostMapping("/generate")
    public ResponseEntity<?> generate(@Valid @RequestBody GenerateGuidanceCaseRequestDto request) {
        return ResponseUtil.SUCCESS(guidanceFlowService.createAndProcess(request.riskEventId()));
    }

    @Operation(summary = "안내 목록", description = "보호자는 내 부모님 것만, 관리자는 전체 (최근 100건)")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: [ { caseId, displayName, caseStatus, riskType, severityCode, sentAt, openedAt, … } ]")})
    @GetMapping
    public ResponseEntity<?> findAllGuidanceCase(@AuthenticationPrincipal JwtPrincipal loginUser) {
        return ResponseUtil.SUCCESS(guidanceCaseService.findAllGuidanceCase(loginUser));
    }

    @Operation(summary = "안내 상세", description = "상태·시각 + 추천 결과(후보와 빠진 이유) + 보낸 알림")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: 안내 상세"),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN_ACCESS (연결되지 않은 부모님의 안내)"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_GUIDANCE_CASE")
    })
    @GetMapping("/{caseId}")
    public ResponseEntity<?> findOne(@AuthenticationPrincipal JwtPrincipal loginUser, @PathVariable Long caseId) {
        FindOneGuidanceCaseResponseDto response = guidanceCaseService.findOne(loginUser, caseId);
        // 부모님 화면과 같은 "걸어서 몇 분"(실제 길 기준)을 보여 준다. 전에는 여기만 직선거리 어림값이라 두 화면의 분이 달랐다
        if (response.getRecommendation() != null) {
            walkRouteService.fill(response.getRecommendation().getCandidates(),
                    response.getRecommendation().getQueryLat(), response.getRecommendation().getQueryLng());
        }
        return ResponseUtil.SUCCESS(response);
    }
}
