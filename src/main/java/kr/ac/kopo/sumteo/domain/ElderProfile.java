package kr.ac.kopo.sumteo.domain;

import jakarta.persistence.*;
import kr.ac.kopo.sumteo.constant.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** #03 elder_profile 한 행 = 부모님 한 분 (계정 없음. 보호자가 등록한다) */
@Entity
@Table(name = "elder_profile")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ElderProfile extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "elder_id")
    private Long elderId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "registered_region_id", nullable = false)
    private Region region;

    @Column(name = "display_name", nullable = false, length = 50)
    private String displayName;      // 호칭 (예: 어머니)

    @Column(nullable = false, length = 20)
    private String phone;

    @Column(name = "registered_lat", precision = 9, scale = 6)
    private BigDecimal registeredLat;   // 집 위치. 없으면 쉼터 추천 없이 안내만 간다

    @Column(name = "registered_lng", precision = 9, scale = 6)
    private BigDecimal registeredLng;

    @Column(name = "consent_sms", nullable = false)
    private Boolean consentSms;      // 문자 수신 동의

    @Column(name = "consented_at")
    private LocalDateTime consentedAt;

    @Column(name = "region_revision", nullable = false)
    private Integer regionRevision;  // 지역이 바뀔 때마다 +1 (규칙 6)

    public boolean hasLocation() {
        return registeredLat != null && registeredLng != null;
    }

    public void updateProfile(String displayName, String phone, BigDecimal lat, BigDecimal lng) {
        this.displayName = displayName;
        this.phone = phone;
        this.registeredLat = lat;
        this.registeredLng = lng;
    }

    /** 지역 변경: 지역 버전을 올린다. 진행 중이던 안내는 Service 가 REGION_CHANGED 로 닫는다 */
    public void changeRegion(Region region) {
        this.region = region;
        this.regionRevision = this.regionRevision + 1;
    }

    public void changeConsent(boolean consent, LocalDateTime now) {
        this.consentSms = consent;
        this.consentedAt = consent ? now : null;
    }
}
