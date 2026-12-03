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

/** #12 recommendation_run 한 행 = 쉼터 추천을 한 번 돌린 기록 */
@Entity
@Table(name = "recommendation_run")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class RecommendationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "run_id")
    private Long runId;

    @Column(name = "elder_id", nullable = false)
    private Long elderId;

    @Column(name = "case_id")
    private Long caseId;             // 안내에 딸린 추천이면 그 번호. 앱 미리보기면 null

    @Column(name = "query_region_id")
    private Long queryRegionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "request_source", nullable = false)
    private RequestSource requestSource;

    @Enumerated(EnumType.STRING)
    @Column(name = "location_source", nullable = false)
    private LocationSource locationSource;

    @Column(name = "query_lat", precision = 6, scale = 3)
    private BigDecimal queryLat;     // 조회 좌표는 소수 3자리(≈100m)로만 저장한다 (규칙 9)

    @Column(name = "query_lng", precision = 6, scale = 3)
    private BigDecimal queryLng;

    @Column(name = "accuracy_m")
    private Integer accuracyM;

    @Column(name = "event_revision")
    private Integer eventRevision;

    @Enumerated(EnumType.STRING)
    @Column(name = "result_code", nullable = false)
    private ResultCode resultCode;

    @Column(name = "evaluated_at", nullable = false)
    private LocalDateTime evaluatedAt;
}
