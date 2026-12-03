package kr.ac.kopo.sumteo.dto.guidance;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.GuidanceCase;
import kr.ac.kopo.sumteo.domain.RiskEvent;
import kr.ac.kopo.sumteo.dto.recommendation.FindOneRecommendationResponseDto;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.List;

/** 안내 상세: 상태·시각 + 가장 최근 추천(후보와 이유) + 보낸 알림. 링크 토큰 해시는 내보내지 않는다 */
@Getter
public class FindOneGuidanceCaseResponseDto {
    private final Long caseId;
    private final Long elderId;
    private final String displayName;
    private final Long riskEventId;
    private final Integer regionRevision;
    private final Integer riskRevision;
    private final CaseStatus caseStatus;
    private final GuidanceMode mode;
    private final LocalDateTime createdAt;
    private final LocalDateTime sentAt;
    private final LocalDateTime openedAt;
    private final LocalDateTime escalatedAt;
    private final LocalDateTime closedAt;
    private final CloseReason closeReason;
    private final LocalDateTime expiresAt;
    private final RiskType riskType;
    private final SeverityCode severityCode;
    private final RiskStatus riskStatus;
    private final Integer riskCurrentRevision;
    private final String regionName;
    private final FindOneRecommendationResponseDto recommendation;
    private final List<DeliverySummaryResponseDto> deliveries;

    public FindOneGuidanceCaseResponseDto(GuidanceCase guidanceCase, FindOneRecommendationResponseDto recommendation,
                                          List<DeliverySummaryResponseDto> deliveries) {
        RiskEvent riskEvent = guidanceCase.getRiskEvent();
        this.caseId = guidanceCase.getCaseId();
        this.elderId = guidanceCase.getElder().getElderId();
        this.displayName = guidanceCase.getElder().getDisplayName();
        this.riskEventId = riskEvent.getRiskEventId();
        this.regionRevision = guidanceCase.getRegionRevision();
        this.riskRevision = guidanceCase.getRiskRevision();
        this.caseStatus = guidanceCase.getCaseStatus();
        this.mode = guidanceCase.getMode();
        this.createdAt = guidanceCase.getCreatedAt();
        this.sentAt = guidanceCase.getSentAt();
        this.openedAt = guidanceCase.getOpenedAt();
        this.escalatedAt = guidanceCase.getEscalatedAt();
        this.closedAt = guidanceCase.getClosedAt();
        this.closeReason = guidanceCase.getCloseReason();
        this.expiresAt = guidanceCase.getExpiresAt();
        this.riskType = riskEvent.getRiskType();
        this.severityCode = riskEvent.getSeverityCode();
        this.riskStatus = riskEvent.getStatus();
        this.riskCurrentRevision = riskEvent.getRevision();
        this.regionName = riskEvent.getRegion().getRegionName();
        this.recommendation = recommendation;
        this.deliveries = deliveries;
    }
}
