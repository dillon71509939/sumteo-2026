package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.constant.RiskAction;
import kr.ac.kopo.sumteo.dto.risk.IngestRiskEventRequestDto;
import kr.ac.kopo.sumteo.dto.risk.IngestRiskEventResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.RiskException;
import kr.ac.kopo.sumteo.service.GuidanceFlowService;
import kr.ac.kopo.sumteo.service.RiskEventService;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "특보 (RiskEvent)", description = "특보 수신 · 중복 · 격상 판정 — API 명세서 26~27")
@RestController
@RequiredArgsConstructor
@RequestMapping("/risk-events")
public class RiskEventController {

    private final GuidanceFlowService guidanceFlowService;
    private final RiskEventService riskEventService;

    @Operation(summary = "특보 넣기 (ADMIN)", description = """
            관리자 콘솔의 시연 버튼. 판정 결과에 따라 안내 생성·재계산·종료까지 이어서 실행합니다.
            응답 action: ISSUED(새 특보) · UPGRADED(격상) · DUPLICATE(같은 특보 — 다시 보내지 않음) · LIFTED(해제)
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { riskEventId, action, revision }"),
            @ApiResponse(responseCode = "400", description = "INVALID_REQUEST · INVALID_SEVERITY"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_REGION"),
            @ApiResponse(responseCode = "409", description = "RISK_NOT_ACTIVE (해제할 특보가 없음)")
    })
    @PostMapping
    public ResponseEntity<?> addRiskEvent(@Valid @RequestBody IngestRiskEventRequestDto request) {
        boolean lifted = "LIFTED".equalsIgnoreCase(request.action());
        IngestRiskEventResponseDto result = guidanceFlowService.ingestRisk(
                request.regionId(), request.riskType(), request.severity(), lifted, null);
        if (result.action() == RiskAction.NOT_ACTIVE) {
            throw new RiskException(ErrorCode.RISK_NOT_ACTIVE);
        }
        return ResponseUtil.SUCCESS(result);
    }

    @Operation(summary = "특보 목록", description = "발효 중인 특보. all=true 면 해제된 것까지 최근 50건")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: [ { riskEventId, riskType, severityCode, revision, statusCode, regionName, caseCount, … } ]")})
    @GetMapping
    public ResponseEntity<?> findAllRiskEvent(@RequestParam(defaultValue = "false") boolean all) {
        return ResponseUtil.SUCCESS(riskEventService.findAllRiskEvent(all));
    }
}
