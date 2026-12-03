package kr.ac.kopo.sumteo.dto.admin;

import kr.ac.kopo.sumteo.domain.CareLink;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 활성이 아닌 연결 한 줄. care_link 상태는 ACTIVE/RELEASED 둘뿐이라 "알림을 보낸 적이 있는가"로 구분해 보여 준다
 * (hadDeliveries = false → 새 요청, 관리자 확인 대기 / true → 예전에 활성이었다가 해제).
 */
@Getter
public class InactiveLinkResponseDto {
    private final Long careLinkId;
    private final String loginId;
    private final String guardianName;
    private final String elderName;
    private final String relationshipLabel;
    private final LocalDateTime createdAt;
    private final boolean hadDeliveries;

    public InactiveLinkResponseDto(CareLink link, boolean hadDeliveries) {
        this.careLinkId = link.getCareLinkId();
        this.loginId = link.getGuardian().getLoginId();
        this.guardianName = link.getGuardian().getDisplayName();
        this.elderName = link.getElder().getDisplayName();
        this.relationshipLabel = link.getRelationshipLabel();
        this.createdAt = link.getCreatedAt();
        this.hadDeliveries = hadDeliveries;
    }
}
