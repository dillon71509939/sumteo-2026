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

/** #15 notification_attempt 한 행 = 실제로 보내 본 한 번 (재시도마다 한 줄씩 늘어난다) */
@Entity
@Table(name = "notification_attempt")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class NotificationAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "attempt_id")
    private Long attemptId;

    @Column(name = "notification_id", nullable = false)
    private Long notificationId;

    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(name = "attempt_no", nullable = false)
    private Integer attemptNo;       // 1 = 처음, 2~4 = 재시도

    @Column(name = "provider_message_id", length = 80)
    private String providerMessageId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_code", nullable = false)
    private AttemptStatus status;

    @Column(name = "error_code", length = 40)
    private String errorCode;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    public void finish(AttemptStatus status, String providerMessageId, String errorCode, LocalDateTime now) {
        this.status = status;
        this.providerMessageId = providerMessageId;
        this.errorCode = errorCode;
        this.finishedAt = now;
    }
}
