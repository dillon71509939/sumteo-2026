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

/** #11 guidance_case 한 행 = 부모님 한 분에게 가는 안내 한 건. 상태가 CREATED → SENT → OPENED/ESCALATED → CLOSED 로 바뀐다 */
@Entity
@Table(name = "guidance_case")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class GuidanceCase extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "case_id")
    private Long caseId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "elder_id", nullable = false)
    private ElderProfile elder;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "risk_event_id", nullable = false)
    private RiskEvent riskEvent;

    @Column(name = "region_revision", nullable = false)
    private Integer regionRevision;

    @Column(name = "risk_revision", nullable = false)
    private Integer riskRevision;    // 이 안내가 지금 따르는 특보 버전

    @Enumerated(EnumType.STRING)
    @Column(name = "case_status", nullable = false)
    private CaseStatus caseStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private GuidanceMode mode;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;        // 부모님 1차 문자가 접수된 시각. 여기서부터 2차 알림까지의 시간을 잰다 (규칙 3)

    @Column(name = "opened_at")
    private LocalDateTime openedAt;      // 부모님이 링크를 처음 연 시각

    @Column(name = "escalated_at")
    private LocalDateTime escalatedAt;   // 보호자에게 2차 알림을 보낸 시각

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "close_reason")
    private CloseReason closeReason;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "web_token_hash", length = 64)
    private String webTokenHash;     // 문자 링크 토큰의 SHA-256. 토큰 자체는 저장하지 않는다

    @Column(name = "expires_at")
    private LocalDateTime expiresAt; // 링크 유효 시각

    public boolean isClosed() {
        return caseStatus == CaseStatus.CLOSED;
    }

    /** CREATED → SENT. 이미 다른 상태면 바꾸지 않는다 */
    public void markSent(LocalDateTime now) {
        if (caseStatus == CaseStatus.CREATED) {
            this.caseStatus = CaseStatus.SENT;
            this.sentAt = now;
        }
    }

    /** 링크 열람 기록. SENT 였다면 OPENED 로 */
    public void markOpened(LocalDateTime now) {
        this.openedAt = now;
        if (caseStatus == CaseStatus.SENT) {
            this.caseStatus = CaseStatus.OPENED;
        }
    }

    public void markEscalated(LocalDateTime now) {
        this.caseStatus = CaseStatus.ESCALATED;
        this.escalatedAt = now;
    }

    public void close(CloseReason reason, LocalDateTime now) {
        this.caseStatus = CaseStatus.CLOSED;
        this.closeReason = reason;
        this.closedAt = now;
    }

    /** 격상 재계산(규칙 5): 새 버전으로 처음부터 다시 — 접수·열람·2차 시각을 비우고 CREATED 로 */
    public void resetForUpgrade(int riskRevision) {
        this.riskRevision = riskRevision;
        this.caseStatus = CaseStatus.CREATED;
        this.sentAt = null;
        this.openedAt = null;
        this.escalatedAt = null;
    }

    public void extendLink(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }
}
