package kr.ac.kopo.sumteo.dto.risk;

import kr.ac.kopo.sumteo.constant.*;

/** action: ISSUED 새 특보 / UPGRADED 격상 / DUPLICATE 같은 특보라 아무것도 안 함 / LIFTED 해제 */
public record IngestRiskEventResponseDto(Long riskEventId, RiskAction action, Integer revision) {}
