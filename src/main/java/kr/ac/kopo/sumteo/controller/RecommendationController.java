package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.dto.recommendation.CreateRecommendationRequestDto;
import kr.ac.kopo.sumteo.dto.recommendation.CreateRecommendationResponseDto;
import kr.ac.kopo.sumteo.dto.recommendation.FindOneRecommendationResponseDto;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.service.RecommendationService;
import kr.ac.kopo.sumteo.service.WalkRouteService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "쉼터 추천 (Recommendation)", description = "쉼터 선택과 제외 사유 — API 명세서 31~32")
@RestController
@RequiredArgsConstructor
@RequestMapping("/recommendations")
public class RecommendationController {

    private final RecommendationService recommendationService;
    private final WalkRouteService walkRouteService;

    @Operation(summary = "댁 근처 안내 가능 쉼터 (평소 확인용)", description = "부모님 집 위치에서 걸어갈 거리 안에, 특보가 나면 안내할 수 있는 무더위 · 한파 쉼터가 몇 곳인지. 바로 추천(direct) / 조건부(conditional) / 가장 가까운 곳. 추천 기록은 남기지 않습니다")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { located, radiusM, heat: { direct, conditional, nearestName, nearestDistanceM, nearestWalkMinutes }, cold: { … } }"),
            @ApiResponse(responseCode = "403", description = "PERMISSION_DENIED (연결되지 않은 부모님)"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_ELDER")
    })
    @GetMapping("/coverage")
    public ResponseEntity<?> findCoverage(@AuthenticationPrincipal JwtPrincipal loginUser, @RequestParam Long elderId) {
        // 추천과 같은 기준(걷는 거리)으로 "가장 가까운 곳"을 고르려고 길 시간을 미리 받아 둔다. 한 번 받은 값은 다시 묻지 않는다
        try {
            double[] start = recommendationService.coverageStart(loginUser, elderId);
            if (start != null) {
                walkRouteService.warm(start[0], start[1], recommendationService.near(start[0], start[1], null));
            }
        } catch (RuntimeException e) {
            // 권한 · 없는 부모님 같은 오류는 아래 findCoverage() 가 원래대로 응답한다
        }
        return ResponseUtil.SUCCESS(recommendationService.findCoverage(loginUser, elderId));
    }

    @Operation(summary = "쉼터 추천 미리보기", description = "지금 시각 기준으로 추천을 돌려 봅니다. 좌표를 비우면 등록된 집 위치를 씁니다. 바로 추천할 곳이 없으면 조건부 후보(conditional=true)를 돌려줍니다. 후보마다 실제 길 기준 도보 시간(walkMinutes)이 붙습니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { runId, resultCode, candidates: [ … ] }"),
            @ApiResponse(responseCode = "400", description = "NO_REGISTERED_LOCATION · NO_SHELTER_FOR_RISK_TYPE · INVALID_COORDINATE"),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN_ACCESS"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_ELDER")
    })
    @PostMapping
    public ResponseEntity<?> addRecommendation(@AuthenticationPrincipal JwtPrincipal loginUser,
                                               @Valid @RequestBody CreateRecommendationRequestDto request) {
        // 추천(트랜잭션) 전에 가까운 쉼터들까지의 길 시간을 미리 받아 둔다 → 걸어서 20분 넘는 곳은 추천에서 빠진다
        try {
            double[] start = recommendationService.startOf(loginUser, request);
            if (start != null) {
                walkRouteService.warm(start[0], start[1], recommendationService.near(start[0], start[1], request.riskType()));
            }
        } catch (RuntimeException e) {
            // 권한 · 없는 부모님 같은 오류는 아래 save() 가 원래대로 응답한다. 길 시간을 못 받아도 추천은 직선거리 판정으로 돈다
        }
        CreateRecommendationResponseDto response = recommendationService.save(loginUser, request);
        walkRouteService.fill(response.candidates());   // 실제 길 기준 "걸어서 몇 분" — 트랜잭션이 끝난 뒤에 바깥 API 를 부른다
        return ResponseUtil.SUCCESS(response);
    }

    @Operation(summary = "추천 결과 조회", description = "추천 1회의 후보 전부. 추천된 곳과, 빠진 곳의 이유")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: 추천 기록 + candidates"),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN_ACCESS"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_RECOMMENDATION")
    })
    @GetMapping("/{runId}")
    public ResponseEntity<?> findOne(@AuthenticationPrincipal JwtPrincipal loginUser, @PathVariable Long runId) {
        FindOneRecommendationResponseDto response = recommendationService.findOne(loginUser, runId);
        walkRouteService.fill(response.getCandidates(), response.getQueryLat(), response.getQueryLng());
        return ResponseUtil.SUCCESS(response);
    }
}
