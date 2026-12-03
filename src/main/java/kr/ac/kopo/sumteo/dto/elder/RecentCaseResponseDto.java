package kr.ac.kopo.sumteo.dto.elder;

import kr.ac.kopo.sumteo.domain.GuidanceCase;
import lombok.Getter;

import java.time.LocalDateTime;

/** 부모님 상세에 붙는 최근 안내 한 줄 */
@Getter
public class RecentCaseResponseDto {
    private final Long caseId;
    private final String caseStatus;
    private final String mode;
    private final LocalDateTime sentAt;
    private final LocalDateTime openedAt;
    private final LocalDateTime escalatedAt;
    private final String riskType;
    private final String severityCode;

    public RecentCaseResponseDto(GuidanceCase guidanceCase) {
        this.caseId = guidanceCase.getCaseId();
        this.caseStatus = guidanceCase.getCaseStatus().name();
        this.mode = guidanceCase.getMode().name();
        this.sentAt = guidanceCase.getSentAt();
        this.openedAt = guidanceCase.getOpenedAt();
        this.escalatedAt = guidanceCase.getEscalatedAt();
        this.riskType = guidanceCase.getRiskEvent().getRiskType().name();
        this.severityCode = guidanceCase.getRiskEvent().getSeverityCode().name();
    }
}
