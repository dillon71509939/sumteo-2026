package kr.ac.kopo.sumteo.dto.guidance;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.GuidanceCase;
import kr.ac.kopo.sumteo.domain.RiskEvent;
import lombok.Getter;

import java.time.LocalDateTime;

/** 안내 목록 한 줄 */
@Getter
public class FindAllGuidanceCaseResponseDto {
    private final Long caseId;
    private final Long elderId;
    private final String displayName;
    private final CaseStatus caseStatus;
    private final GuidanceMode mode;
    private final Integer riskRevision;
    private final LocalDateTime createdAt;
    private final LocalDateTime sentAt;
    private final LocalDateTime openedAt;
    private final LocalDateTime escalatedAt;
    private final LocalDateTime closedAt;
    private final CloseReason closeReason;
    private final RiskType riskType;
    private final SeverityCode severityCode;
    private final RiskStatus riskStatus;
    private final String regionName;

    public FindAllGuidanceCaseResponseDto(GuidanceCase guidanceCase) {
        RiskEvent riskEvent = guidanceCase.getRiskEvent();
        this.caseId = guidanceCase.getCaseId();
        this.elderId = guidanceCase.getElder().getElderId();
        this.displayName = guidanceCase.getElder().getDisplayName();
        this.caseStatus = guidanceCase.getCaseStatus();
        this.mode = guidanceCase.getMode();
        this.riskRevision = guidanceCase.getRiskRevision();
        this.createdAt = guidanceCase.getCreatedAt();
        this.sentAt = guidanceCase.getSentAt();
        this.openedAt = guidanceCase.getOpenedAt();
        this.escalatedAt = guidanceCase.getEscalatedAt();
        this.closedAt = guidanceCase.getClosedAt();
        this.closeReason = guidanceCase.getCloseReason();
        this.riskType = riskEvent.getRiskType();
        this.severityCode = riskEvent.getSeverityCode();
        this.riskStatus = riskEvent.getStatus();
        this.regionName = riskEvent.getRegion().getRegionName();
    }
}
