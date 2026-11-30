package kr.ac.kopo.sumteo.dto.notification;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.NotificationDelivery;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.List;

/** 발송 목록 한 줄 = 발송 작업 + 시도 이력 */
@Getter
public class FindAllNotificationResponseDto {
    private final Long notificationId;
    private final Long caseId;
    private final Long elderId;
    private final String displayName;
    private final RecipientType recipientType;
    private final ChannelCode channelCode;
    private final NotificationType notificationType;
    private final DeliveryStatus statusCode;
    private final Origin messageOrigin;
    private final Integer eventRevision;
    private final LocalDateTime createdAt;
    private final String messageSnapshot;
    private final List<AttemptResponseDto> attempts;

    public FindAllNotificationResponseDto(NotificationDelivery delivery, List<AttemptResponseDto> attempts) {
        this.notificationId = delivery.getNotificationId();
        this.caseId = delivery.getGuidanceCase().getCaseId();
        this.elderId = delivery.getElder().getElderId();
        this.displayName = delivery.getElder().getDisplayName();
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
