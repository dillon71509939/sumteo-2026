package kr.ac.kopo.sumteo.dto.notification;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.CareLink;
import kr.ac.kopo.sumteo.domain.NotificationDelivery;
import kr.ac.kopo.sumteo.util.TextUtil;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 발송 목록 한 줄 = 발송 작업 + 시도 이력.
 * 호칭("어머니")만으로는 누구네 어머니인지 알 수 없어서, 받는 사람을 풀어 쓴 값 3개를 함께 준다:
 *   recipientName   받는 사람 — 부모님이면 호칭, 보호자면 보호자 이름
 *   recipientDetail 구분할 값 — 부모님이면 가운데를 가린 전화번호, 보호자면 아이디
 *   familyNote      어느 가족인가 — 부모님이면 "보호자: 딸 A(daughter)", 보호자면 "어머니의 자녀"
 */
@Getter
public class FindAllNotificationResponseDto {
    private final Long notificationId;
    private final Long caseId;
    private final Long elderId;
    private final String displayName;
    private final RecipientType recipientType;
    private final String recipientName;
    private final String recipientDetail;
    private final String familyNote;
    private final ChannelCode channelCode;
    private final NotificationType notificationType;
    private final DeliveryStatus statusCode;
    private final Origin messageOrigin;
    private final Integer eventRevision;
    private final LocalDateTime createdAt;
    private final String messageSnapshot;
    private final List<AttemptResponseDto> attempts;

    /** @param guardians 그 부모님의 보호자들 — "딸 A(daughter), 아들 B(son01)" (부모님에게 보낸 줄에 쓴다) */
    public FindAllNotificationResponseDto(NotificationDelivery delivery, List<AttemptResponseDto> attempts, String guardians) {
        this.notificationId = delivery.getNotificationId();
        this.caseId = delivery.getGuidanceCase().getCaseId();
        this.elderId = delivery.getElder().getElderId();
        this.displayName = delivery.getElder().getDisplayName();
        this.recipientType = delivery.getRecipientType();
        CareLink link = delivery.getCareLink();
        if (delivery.getRecipientType() == RecipientType.GUARDIAN && link != null) {
            this.recipientName = link.getGuardian().getDisplayName();
            this.recipientDetail = link.getGuardian().getLoginId();
            this.familyNote = delivery.getElder().getDisplayName()
                    + (link.getRelationshipLabel() == null || link.getRelationshipLabel().isBlank() ? "의 보호자" : "의 " + link.getRelationshipLabel());
        } else {
            this.recipientName = delivery.getElder().getDisplayName();
            this.recipientDetail = TextUtil.hidePhoneMiddle(delivery.getElder().getPhone());
            this.familyNote = guardians == null || guardians.isBlank() ? null : "보호자: " + guardians;
        }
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
