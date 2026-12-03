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

/** #10 risk_event 한 행 = 한 지역의 특보 한 건 */
@Entity
@Table(name = "risk_event")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class RiskEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "risk_event_id")
    private Long riskEventId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "region_id", nullable = false)
    private Region region;

    @Column(name = "current_source_record_id")
    private Long currentSourceRecordId;   // 공공 API 원문 번호. 관리자가 직접 넣은 특보면 null

    @Column(name = "event_key", nullable = false, unique = true, length = 80)
    private String eventKey;         // 지역코드:종류:날짜

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_type", nullable = false)
    private RiskType riskType;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity_code", nullable = false)
    private SeverityCode severityCode;

    @Column(nullable = false)
    private Integer revision;        // 격상될 때마다 +1

    @Enumerated(EnumType.STRING)
    @Column(name = "status_code", nullable = false)
    private RiskStatus status;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "ended_at")
    private LocalDateTime endedAt;

    public boolean isActive() {
        return status == RiskStatus.ACTIVE;
    }

    /** 격상: 단계를 올리고 버전을 +1 */
    public void upgrade(SeverityCode severityCode, Long sourceRecordId) {
        this.severityCode = severityCode;
        this.revision = this.revision + 1;
        if (sourceRecordId != null) {
            this.currentSourceRecordId = sourceRecordId;
        }
    }

    public void lift(LocalDateTime now) {
        this.status = RiskStatus.LIFTED;
        this.endedAt = now;
    }
}
