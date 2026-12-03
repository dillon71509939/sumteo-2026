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

/** #14 notification_delivery 한 행 = 받는 사람 한 명에게 보낼 알림 한 건 (보낼 문장을 그대로 담아 둔다) */
@Entity
@Table(name = "notification_delivery")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class NotificationDelivery extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "notification_id")
    private Long notificationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "case_id", nullable = false)
    private GuidanceCase guidanceCase;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "elder_id", nullable = false)
    private ElderProfile elder;

    /** 보호자에게 가는 알림이면 그 연결. 부모님에게 가는 문자면 null (규칙 8) */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "care_link_id")
    private CareLink careLink;

    @Column(name = "run_id")
    private Long runId;

    @Column(name = "llm_execution_id")
    private Long llmExecutionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_type", nullable = false)
    private RecipientType recipientType;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel_code", nullable = false)
    private ChannelCode channelCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "notification_type", nullable = false)
    private NotificationType notificationType;

    @Column(name = "message_snapshot", nullable = false, columnDefinition = "TEXT")
    private String messageSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "message_origin", nullable = false)
    private Origin messageOrigin;    // 문장을 만든 쪽: RULE(템플릿) / LLM

    @Column(name = "event_revision", nullable = false)
    private Integer eventRevision;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_code", nullable = false)
    private DeliveryStatus status;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 191)
    private String idempotencyKey;   // 같은 알림을 두 번 만들지 않기 위한 열쇠 (규칙 7)

    /** 아직 안 나간 발송인가 (처음 보낼 것 · 실패해서 다시 보낼 것) */
    public boolean isWaiting() {
        return status == DeliveryStatus.PENDING || status == DeliveryStatus.FAILED;
    }

    public void changeStatus(DeliveryStatus status) {
        this.status = status;
    }

    public void cancel() {
        this.status = DeliveryStatus.CANCELLED;
    }
}
