package kr.ac.kopo.sumteo.dto.carelink;

import kr.ac.kopo.sumteo.domain.CareLink;
import kr.ac.kopo.sumteo.domain.ElderProfile;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 내 연결 목록 한 줄 = 연결 + 그 부모님 정보 + 가장 최근 안내 상태 */
@Getter
public class FindAllCareLinkResponseDto {
    private final Long careLinkId;
    private final Long elderId;
    private final String relationshipLabel;
    private final String statusCode;
    private final LocalDateTime createdAt;
    private final String displayName;
    private final String phone;
    private final Boolean consentSms;
    private final BigDecimal registeredLat;
    private final BigDecimal registeredLng;
    private final String regionName;
    private final String lastCaseStatus;

    public FindAllCareLinkResponseDto(CareLink link, String lastCaseStatus) {
        ElderProfile elder = link.getElder();
        this.careLinkId = link.getCareLinkId();
        this.elderId = elder.getElderId();
        this.relationshipLabel = link.getRelationshipLabel();
        this.statusCode = link.getStatus().name();
        this.createdAt = link.getCreatedAt();
        this.displayName = elder.getDisplayName();
        this.phone = elder.getPhone();
        this.consentSms = elder.getConsentSms();
        this.registeredLat = elder.getRegisteredLat();
        this.registeredLng = elder.getRegisteredLng();
        this.regionName = elder.getRegion().getRegionName();
        this.lastCaseStatus = lastCaseStatus;
    }
}
