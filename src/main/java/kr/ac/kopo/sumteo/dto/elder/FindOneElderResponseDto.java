package kr.ac.kopo.sumteo.dto.elder;

import kr.ac.kopo.sumteo.domain.ElderProfile;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 부모님 상세: 등록 정보 + 연결된 보호자 수 + 최근 안내 5건 */
@Getter
public class FindOneElderResponseDto {
    private final Long elderId;
    private final Long registeredRegionId;
    private final String regionName;
    private final String displayName;
    private final String phone;
    private final BigDecimal registeredLat;
    private final BigDecimal registeredLng;
    private final Boolean consentSms;
    private final LocalDateTime consentedAt;
    private final Integer regionRevision;
    private final LocalDateTime createdAt;
    private final long guardianCount;
    private final List<RecentCaseResponseDto> recentCases;

    public FindOneElderResponseDto(ElderProfile elder, long guardianCount, List<RecentCaseResponseDto> recentCases) {
        this.elderId = elder.getElderId();
        this.registeredRegionId = elder.getRegion().getRegionId();
        this.regionName = elder.getRegion().getRegionName();
        this.displayName = elder.getDisplayName();
        this.phone = elder.getPhone();
        this.registeredLat = elder.getRegisteredLat();
        this.registeredLng = elder.getRegisteredLng();
        this.consentSms = elder.getConsentSms();
        this.consentedAt = elder.getConsentedAt();
        this.regionRevision = elder.getRegionRevision();
        this.createdAt = elder.getCreatedAt();
        this.guardianCount = guardianCount;
        this.recentCases = recentCases;
    }
}
