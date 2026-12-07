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

/** #07 shelter 한 행 = 쉼터 한 곳 */
@Entity
@Table(name = "shelter")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class Shelter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "shelter_id")
    private Long shelterId;

    /** 이 쉼터 정보의 근거가 된 가장 최근 원문 */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "current_source_record_id", nullable = false)
    private SourceRecord currentSourceRecord;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "region_id", nullable = false)
    private Region region;

    @Column(name = "shelter_name", nullable = false, length = 100)
    private String shelterName;

    @Column(length = 200)
    private String address;

    @Column(nullable = false, precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(nullable = false, precision = 9, scale = 6)
    private BigDecimal longitude;

    private Integer capacity;

    @Enumerated(EnumType.STRING)
    @Column(name = "shelter_type", nullable = false)
    private ShelterType shelterType;

    @Enumerated(EnumType.STRING)
    @Column(name = "eligibility_code", nullable = false)
    private EligibilityCode eligibilityCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "hours_status", nullable = false)
    private HoursStatus hoursStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "coordinate_status", nullable = false)
    private CoordinateStatus coordinateStatus;

    @Column(name = "is_active", nullable = false)
    private Boolean active;

    /** 같은 시설의 새 원문을 받았을 때: 내용을 새 값으로 바꾼다 */
    public void updateFromSource(SourceRecord source, Region region, String shelterName, String address,
                                 BigDecimal latitude, BigDecimal longitude, Integer capacity, EligibilityCode eligibilityCode) {
        this.currentSourceRecord = source;
        this.region = region;
        this.shelterName = shelterName;
        this.address = address;
        this.latitude = latitude;
        this.longitude = longitude;
        this.capacity = capacity;
        this.eligibilityCode = eligibilityCode;
        this.coordinateStatus = CoordinateStatus.VERIFIED;
        this.active = true;
    }

    /** 추천 · 목록에서 내린다 (시연용 샘플 쉼터를 실제 자료가 들어온 뒤에 내릴 때) */
    public void deactivate() {
        this.active = false;
    }

    public void changeHoursStatus(HoursStatus hoursStatus) {
        this.hoursStatus = hoursStatus;
    }
}
