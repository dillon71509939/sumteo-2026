package kr.ac.kopo.sumteo.dto.risk;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.RiskEvent;
import lombok.Getter;

import java.time.LocalDateTime;

/** 특보 목록 한 줄. caseCount = 이 특보로 만든 안내 건수 */
@Getter
public class FindAllRiskEventResponseDto {
    private final Long riskEventId;
    private final String eventKey;
    private final RiskType riskType;
    private final SeverityCode severityCode;
    private final Integer revision;
    private final RiskStatus statusCode;
    private final LocalDateTime startedAt;
    private final LocalDateTime endedAt;
    private final String regionName;
    private final long caseCount;

    public FindAllRiskEventResponseDto(RiskEvent riskEvent, long caseCount) {
        this.riskEventId = riskEvent.getRiskEventId();
        this.eventKey = riskEvent.getEventKey();
        this.riskType = riskEvent.getRiskType();
        this.severityCode = riskEvent.getSeverityCode();
        this.revision = riskEvent.getRevision();
        this.statusCode = riskEvent.getStatus();
        this.startedAt = riskEvent.getStartedAt();
        this.endedAt = riskEvent.getEndedAt();
        this.regionName = riskEvent.getRegion().getRegionName();
        this.caseCount = caseCount;
    }
}
