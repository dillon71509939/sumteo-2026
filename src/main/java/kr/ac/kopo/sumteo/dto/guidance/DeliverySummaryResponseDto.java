package kr.ac.kopo.sumteo.dto.guidance;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.NotificationDelivery;
import lombok.Getter;

import java.time.LocalDateTime;

/** 안내 상세에 붙는 발송 한 줄 (attempts = 시도 횟수) */
@Getter
public class DeliverySummaryResponseDto {
    private final Long notificationId;
    private final RecipientType recipientType;
    private final ChannelCode channelCode;
    private final NotificationType notificationType;
    private final DeliveryStatus statusCode;
    private final Origin messageOrigin;
    private final Integer eventRevision;
    private final LocalDateTime createdAt;
    private final String messageSnapshot;
    private final long attempts;

    public DeliverySummaryResponseDto(NotificationDelivery delivery, long attempts) {
        this.notificationId = delivery.getNotificationId();
        this.recipientType = delivery.getRecipientType();
        this.channelCode = delivery.getChannelCode();
        this.notificationType = delivery.getNotificationType();
        this.statusCode = delivery.getStatus();
        this.messageOrigin = delivery.getMessageOrigin();
        this.eventRevision = delivery.getEventRevision();
        this.createdAt = delivery.getCreatedAt();
        this.messageSnapshot = delivery.getMessageSnapshot();
        this.attempts = attempts;
    }
}
