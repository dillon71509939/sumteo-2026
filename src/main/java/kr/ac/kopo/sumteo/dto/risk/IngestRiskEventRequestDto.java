package kr.ac.kopo.sumteo.dto.risk;

import jakarta.validation.constraints.*;

import kr.ac.kopo.sumteo.constant.*;

/**
 * 특보 넣기 요청 (관리자 콘솔의 시연 버튼).
 * action: ISSUED(발효·격상, 기본) 또는 LIFTED(해제). 해제일 때 severity 는 없어도 된다.
 * severity: 폭염·한파는 ADVISORY·WARNING, 미세먼지는 BAD·VERY_BAD
 */
public record IngestRiskEventRequestDto(
        @NotNull Long regionId,
        @NotNull RiskType riskType,
        SeverityCode severity,
        String action
) {}
