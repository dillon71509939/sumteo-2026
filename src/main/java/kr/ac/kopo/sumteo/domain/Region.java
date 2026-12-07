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

/** #04 region 한 행 = 기준 지역 (인천광역시 1 + 군·구 11) */
@Entity
@Table(name = "region")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class Region {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "region_id")
    private Long regionId;

    /** 위 지역. 군·구의 parent 는 인천광역시, 인천광역시의 parent 는 null */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_region_id")
    private Region parent;

    @Column(name = "region_code", nullable = false, unique = true, length = 20)
    private String regionCode;

    @Column(name = "region_name", nullable = false, length = 60)
    private String regionName;

    @Column(name = "kma_area_code", length = 20)
    private String kmaAreaCode;      // 기상청 특보구역 코드

    @Column(name = "air_station_id", length = 30)
    private String airStationId;     // 에어코리아 측정소 이름

    /** 시군구 코드를 바꾼다 (행정구역 개편으로 코드가 새로 정해졌을 때) */
    public void changeRegionCode(String regionCode) {
        this.regionCode = regionCode;
    }
}
