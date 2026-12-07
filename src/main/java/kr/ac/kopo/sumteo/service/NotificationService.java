package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.client.MessageSender;
import kr.ac.kopo.sumteo.constant.AttemptStatus;
import kr.ac.kopo.sumteo.constant.ChannelCode;
import kr.ac.kopo.sumteo.constant.DeliveryStatus;
import kr.ac.kopo.sumteo.constant.LinkStatus;
import kr.ac.kopo.sumteo.constant.NotificationType;
import kr.ac.kopo.sumteo.constant.RecipientType;
import kr.ac.kopo.sumteo.domain.AppUser;
import kr.ac.kopo.sumteo.domain.CareLink;
import kr.ac.kopo.sumteo.domain.ElderProfile;
import kr.ac.kopo.sumteo.domain.GuidanceCase;
import kr.ac.kopo.sumteo.domain.NotificationAttempt;
import kr.ac.kopo.sumteo.domain.NotificationDelivery;
import kr.ac.kopo.sumteo.dto.notification.AttemptResponseDto;
import kr.ac.kopo.sumteo.dto.notification.FindAllNotificationResponseDto;
import kr.ac.kopo.sumteo.dto.notification.RetryNotificationResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.NotificationException;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.repository.CareLinkRepository;
import kr.ac.kopo.sumteo.repository.GuidanceCaseRepository;
import kr.ac.kopo.sumteo.repository.NotificationAttemptRepository;
import kr.ac.kopo.sumteo.repository.NotificationDeliveryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * F10 발송의 "DB 쪽" 일 (#14 · #15, 규칙 1·2·3·7·8). 실제로 내보내는 것은 GuidanceFlowService 가 MessageSender 로 한다.
 *
 * 발송은 네 걸음이다.
 *   ① due()      누구에게 보내야 하나 (동의 · 활성 연결 확인 + 이미 만든 알림은 제외)
 *   ② enqueue()  받는 사람 1명당 notification_delivery 1행을 PENDING 으로 (같은 열쇠가 이미 있으면 만들지 않는다)
 *   ③ begin()    보내기 직전: 시도 행(STARTED) 만들고 SENDING 으로         ← 여기서 커밋
 *      (GuidanceFlowService 가 실제 발송)
 *   ④ finish()   결과 기록: SENT / FAILED / UNKNOWN                          ← 따로 커밋
 * ③과 ④를 다른 트랜잭션으로 나눈 이유: 외부로 보내는 동안 DB 잠금을 잡지 않기 위해서, 그리고
 * "보내기 시작했다"는 기록이 먼저 남아 있어야 중간에 서버가 죽어도 두 번 보내지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {

    /** 실패하면 3번까지 다시 보낸다 (기획안 F10) → 한 건당 시도는 처음 1번 + 재시도 3번 = 최대 4번 */
    public static final int MAX_RETRIES = 3;
    public static final int MAX_ATTEMPTS = 1 + MAX_RETRIES;
    private static final int STUCK_MINUTES = 5;

    private static final List<DeliveryStatus> WAITING = List.of(DeliveryStatus.PENDING, DeliveryStatus.FAILED);

    /** 받는 사람 1명. receiverId = 부모님이면 elder_id, 보호자면 user_id (멱등키에 들어간다) */
    public record Recipient(RecipientType type, Long careLinkId, Long receiverId, ChannelCode channel) {
    }

    /** begin() 이 넘겨주는 "보낼 것". skipped 가 있으면 보내지 않는다 (그 이유) */
    public record SendJob(Long notificationId, Long attemptId, int attemptNo, ChannelCode channel,
                          String address, String title, String text, String skipped) {
        static SendJob skip(Long notificationId, String reason) {
            return new SendJob(notificationId, null, 0, null, null, null, null, reason);
        }

        public boolean isSkipped() {
            return skipped != null;
        }
    }

    private final NotificationDeliveryRepository notificationDeliveryRepository;
    private final NotificationAttemptRepository notificationAttemptRepository;
    private final CareLinkRepository careLinkRepository;
    private final GuidanceCaseRepository guidanceCaseRepository;

    @Value("${sumteo.demo.mode}")
    private boolean demoMode;
    @Value("${sumteo.demo.guardian-channel}")
    private ChannelCode demoGuardianChannel;
    @Value("${sumteo.demo.elder-channel}")
    private ChannelCode demoElderChannel;
    @Value("${sumteo.sender.smtp.test-to}")
    private String demoEmailTo;

    /** 멱등키(규칙 7): 같은 안내 · 같은 특보 버전 · 같은 사람 · 같은 종류의 알림은 한 번만 만든다 */
    private static String idempotencyKey(GuidanceCase guidanceCase, Recipient recipient, NotificationType type) {
        return guidanceCase.getCaseId() + ":" + guidanceCase.getRiskRevision() + ":" + recipient.type() + ":" + recipient.receiverId() + ":" + type;
    }

    /**
     * 부모님 문자의 채널. 실운영은 SMS. 시연 모드는 MOCK 이 기본이고, elder-channel 이 EMAIL 이면
     * 문자와 똑같은 문장(링크 포함)을 시험 메일 주소로 보낸다 — 실제 문자 대신 받는 화면을 보여 주려는 것.
     */
    private ChannelCode elderChannel() {
        if (!demoMode) {
            return ChannelCode.SMS;
        }
        return demoElderChannel == ChannelCode.EMAIL ? ChannelCode.EMAIL : ChannelCode.MOCK;
    }

    /** 메일은 여러 통이 한 주소로 가므로 제목만 보고 누구에게 가는 어떤 알림인지 알 수 있게 한다 */
    private static String mailTitle(NotificationDelivery delivery) {
        String who = delivery.getRecipientType() == RecipientType.GUARDIAN ? "보호자 알림" : "부모님께 가는 문자";
        String kind = switch (delivery.getNotificationType()) {
            case FIRST -> "1차 안내";
            case ESCALATION -> "2차 알림 (부모님이 아직 안 여심)";
            case LIFTED -> "해제 안내";
        };
        // 부모님이 여러 분이면 같은 제목의 메일이 여러 통 오므로 어느 분 건인지 호칭을 붙인다
        String elderName = delivery.getGuidanceCase().getElder().getDisplayName();
        return "[숨터] " + who + " (" + elderName + ") · " + kind;
    }

    // ───────────── ① 누구에게 ─────────────
    /**
     * 이번에 새로 보내야 할 사람들.
     *  - 부모님: 문자 동의가 있을 때만 (includeElder = false 면 제외 — 2차 알림은 보호자에게만)
     *  - 보호자: 활성(ACTIVE) 연결마다 1명
     *  - 같은 열쇠의 알림이 이미 있으면 뺀다 → 같은 요청을 두 번 받아도 문자가 두 번 가지 않는다
     */
    public List<Recipient> due(GuidanceCase guidanceCase, NotificationType type, boolean includeElder) {
        ElderProfile elder = guidanceCase.getElder();
        List<Recipient> all = new ArrayList<>();
        if (includeElder && Boolean.TRUE.equals(elder.getConsentSms())) {
            all.add(new Recipient(RecipientType.ELDER, null, elder.getElderId(), elderChannel()));
        }
        for (CareLink link : careLinkRepository.findByElder_ElderIdAndStatusOrderByCareLinkId(elder.getElderId(), LinkStatus.ACTIVE)) {
            AppUser guardian = link.getGuardian();
            ChannelCode channel = demoMode ? demoGuardianChannel : ChannelCode.PUSH;
            if (demoMode && channel == ChannelCode.PUSH && guardian.getPushToken() == null) {
                channel = ChannelCode.MOCK;   // 시연: 기기 토큰이 없는 보호자는 모의 발송
            }
            all.add(new Recipient(RecipientType.GUARDIAN, link.getCareLinkId(), guardian.getUserId(), channel));
        }
        return all.stream()
                .filter(recipient -> !notificationDeliveryRepository.existsByIdempotencyKey(idempotencyKey(guidanceCase, recipient, type)))
                .toList();
    }

    // ───────────── ② 발송 작업 만들기 ─────────────
    /** @return 만든 발송 작업 번호. 같은 열쇠의 알림이 이미 있어 만들지 않았으면 null */
    @Transactional
    public Long enqueue(GuidanceCase guidanceCase, Long runId, NotificationType type, Recipient recipient, MessageService.Message message) {
        String key = idempotencyKey(guidanceCase, recipient, type);
        if (notificationDeliveryRepository.existsByIdempotencyKey(key)) {
            return null;   // 같은 열쇠의 알림이 이미 있다 → 만들지 않는다 (규칙 7)
        }
        NotificationDelivery delivery = NotificationDelivery.builder()
                .guidanceCase(guidanceCase)
                .elder(guidanceCase.getElder())
                .careLink(recipient.careLinkId() == null ? null : careLinkRepository.getReferenceById(recipient.careLinkId()))
                .runId(runId)
                .llmExecutionId(message.llmExecutionId())
                .recipientType(recipient.type())
                .channelCode(recipient.channel())
                .notificationType(type)
                .messageSnapshot(message.text())
                .messageOrigin(message.origin())
                .eventRevision(guidanceCase.getRiskRevision())
                .status(DeliveryStatus.PENDING)
                .idempotencyKey(key)
                .build();
        notificationDeliveryRepository.save(delivery);
        return delivery.getNotificationId();
    }

    // ───────────── ③ 보내기 직전 ─────────────
    /**
     * PENDING(처음)·FAILED(재시도)만 보낸다. UNKNOWN 은 결과를 확인하기 전까지 다시 보내지 않는다 (규칙 2: 두 번 가는 것 방지).
     * 그 사이 안내가 종료됐으면(해제·동의 철회 등) 취소한다 — 해제 안내(LIFTED)만 예외.
     */
    @Transactional
    public SendJob begin(Long notificationId) {
        NotificationDelivery delivery = notificationDeliveryRepository.findByIdForUpdate(notificationId)
                .orElseThrow(() -> new NotificationException(ErrorCode.NOT_FOUND_NOTIFICATION));
        if (!delivery.isWaiting()) {
            return SendJob.skip(notificationId, delivery.getStatus().name());
        }
        int attemptNo = (int) notificationAttemptRepository.countByNotificationId(notificationId) + 1;
        if (attemptNo > MAX_ATTEMPTS) {
            return SendJob.skip(notificationId, "MAX_ATTEMPTS");
        }
        if (delivery.getGuidanceCase().isClosed() && delivery.getNotificationType() != NotificationType.LIFTED) {
            delivery.cancel();
            return SendJob.skip(notificationId, "CASE_CLOSED");
        }
        NotificationAttempt attempt = NotificationAttempt.builder()
                .notificationId(notificationId)
                .attemptNo(attemptNo)
                .status(AttemptStatus.STARTED)
                .startedAt(LocalDateTime.now())
                .build();
        notificationAttemptRepository.save(attempt);
        delivery.changeStatus(DeliveryStatus.SENDING);

        String title = delivery.getChannelCode() == ChannelCode.EMAIL ? mailTitle(delivery)
                : delivery.getRecipientType() == RecipientType.GUARDIAN ? "숨터 알림" : "숨터 안내";
        return new SendJob(notificationId, attempt.getAttemptId(), attemptNo, delivery.getChannelCode(),
                address(delivery), title, delivery.getMessageSnapshot(), null);
    }

    /** 채널별 받는 주소: SMS = 전화번호, PUSH = 기기 토큰, EMAIL = 시험 주소(설정값), MOCK = 표시용 글자 */
    private String address(NotificationDelivery delivery) {
        if (delivery.getChannelCode() == ChannelCode.EMAIL) {
            return demoEmailTo;
        }
        if (delivery.getRecipientType() == RecipientType.ELDER) {
            return delivery.getElder().getPhone();
        }
        AppUser guardian = delivery.getCareLink().getGuardian();
        return delivery.getChannelCode() == ChannelCode.PUSH ? guardian.getPushToken() : "보호자 " + guardian.getDisplayName();
    }

    // ───────────── ④ 결과 기록 ─────────────
    /**
     * 규칙 3: "문자 접수 시각(sent_at)" = 부모님 1차 문자가 접수된 시각. 여기서부터 2차 알림까지의 시간(기본 30분)을 잰다.
     * 실운영은 SMS 채널, 시연 모드는 MOCK(또는 문자 대신 보내는 EMAIL) 채널의 완료 시각을 같은 자리에 쓴다. 보호자 알림·재시도로는 바꾸지 않는다.
     */
    @Transactional
    public RetryNotificationResponseDto finish(SendJob job, MessageSender.Outcome outcome) {
        LocalDateTime now = LocalDateTime.now();
        NotificationAttempt attempt = notificationAttemptRepository.findById(job.attemptId()).orElseThrow();
        attempt.finish(outcome.status(), outcome.providerMessageId(), outcome.errorCode(), now);

        NotificationDelivery delivery = notificationDeliveryRepository.findByIdForUpdate(job.notificationId()).orElseThrow();
        delivery.changeStatus(DeliveryStatus.valueOf(outcome.status().name()));   // SENT · FAILED · UNKNOWN 은 이름이 같다

        boolean elderFirst = delivery.getRecipientType() == RecipientType.ELDER && delivery.getNotificationType() == NotificationType.FIRST;
        boolean countsAsSms = job.channel() == ChannelCode.SMS || (demoMode && (job.channel() == ChannelCode.MOCK || job.channel() == ChannelCode.EMAIL));
        if (outcome.status() == AttemptStatus.SENT && elderFirst && countsAsSms) {
            guidanceCaseRepository.findByIdForUpdate(delivery.getGuidanceCase().getCaseId())
                    .ifPresent(guidanceCase -> guidanceCase.markSent(now));   // CREATED 일 때만 SENT 로 바뀐다
        }
        return new RetryNotificationResponseDto(job.notificationId(), job.attemptNo(), outcome.status(), outcome.errorCode());
    }

    // ───────────── 취소 ─────────────
    /**
     * 안내 1건의 아직 안 나간 알림(PENDING·FAILED)을 취소한다.
     * @param type 주면 그 종류만 (부모님이 열람하면 2차 알림만 취소 — 규칙 4). null 이면 전부
     */
    @Transactional
    public void cancelWaiting(Long caseId, NotificationType type) {
        for (NotificationDelivery delivery : notificationDeliveryRepository.findByGuidanceCase_CaseIdAndStatusIn(caseId, WAITING)) {
            if (type == null || delivery.getNotificationType() == type) {
                delivery.cancel();
            }
        }
    }

    /** 보호자 1명(연결 1건) 몫의 아직 안 나간 알림을 취소한다 (연결 해제 — 규칙 6) */
    @Transactional
    public void cancelWaitingOfCareLink(Long careLinkId) {
        notificationDeliveryRepository.findByCareLink_CareLinkIdAndStatusIn(careLinkId, WAITING)
                .forEach(NotificationDelivery::cancel);
    }

    // ───────────── 멈춘 발송 정리 · 재시도 대상 ─────────────
    /** 5분 넘게 "보내는 중"으로 멈춰 있는 발송 번호 (보내는 도중 서버가 꺼진 경우) */
    public List<Long> findStuckSendingIds() {
        return notificationDeliveryRepository.findStuckSendingIds(LocalDateTime.now().minusMinutes(STUCK_MINUTES));
    }

    /**
     * 멈춘 발송 1건을 결과 불명(UNKNOWN)으로 정리한다. 실제로 갔을 수도 있으므로 다시 보내지 않는다 (규칙 2).
     * 부모님 1차 문자가 UNKNOWN 이면 안내는 SENT 가 되지 않고, 그래서 "미열람 2차 알림"으로도 가지 않는다 — 발송 문제로 남는다.
     */
    @Transactional
    public void markUnknown(Long notificationId) {
        NotificationDelivery delivery = notificationDeliveryRepository.findByIdForUpdate(notificationId).orElseThrow();
        if (delivery.getStatus() != DeliveryStatus.SENDING) {
            return;   // 그 사이 결과가 기록됐다
        }
        LocalDateTime now = LocalDateTime.now();
        notificationAttemptRepository.findFirstByNotificationIdOrderByAttemptNoDesc(notificationId)
                .filter(attempt -> attempt.getStatus() == AttemptStatus.STARTED)
                .ifPresent(attempt -> attempt.finish(AttemptStatus.UNKNOWN, null, "NO_RESULT", now));
        delivery.changeStatus(DeliveryStatus.UNKNOWN);
    }

    /** 자동 재시도할 발송 번호: 실패(FAILED)했고 시도 횟수가 남은 것 (한 번에 50건까지) */
    public List<Long> findRetryTargetIds() {
        return notificationDeliveryRepository.findRetryTargetIds(MAX_ATTEMPTS, PageRequest.of(0, 50));
    }

    /** 관리자 수동 재시도 전 확인: 실패(FAILED) 상태이고 재시도 횟수가 남아 있어야 한다 */
    public void checkRetryable(Long notificationId) {
        NotificationDelivery delivery = notificationDeliveryRepository.findById(notificationId)
                .orElseThrow(() -> new NotificationException(ErrorCode.NOT_FOUND_NOTIFICATION));
        if (delivery.getStatus() != DeliveryStatus.FAILED) {
            throw new NotificationException(ErrorCode.NOT_RETRYABLE, "현재 상태: " + delivery.getStatus());
        }
        if (notificationAttemptRepository.countByNotificationId(notificationId) >= MAX_ATTEMPTS) {
            throw new NotificationException(ErrorCode.RETRY_LIMIT_REACHED);
        }
    }

    // ───────────── API 36: 발송 결과·시도 이력 ─────────────
    /**
     * 관리자는 전체, 보호자는 자기 부모님 것만 (최근 200건).
     * @param recipientType 받는 사람으로 거르기 (부모님 문자만 / 보호자 알림만). null 이면 둘 다
     * @param date          그 날 만든 발송만. null 이면 날짜로 거르지 않는다 (이슈 #1)
     */
    public List<FindAllNotificationResponseDto> findAllNotification(JwtPrincipal loginUser, Long caseId, DeliveryStatus status,
                                                                    RecipientType recipientType, LocalDate date) {
        LocalDateTime fromAt = date == null ? null : date.atStartOfDay();
        LocalDateTime toAt = date == null ? null : date.plusDays(1).atStartOfDay();
        Long guardianId = loginUser.isAdmin() ? null : loginUser.getUserId();
        Map<Long, String> guardiansByElder = new HashMap<>();   // 같은 부모님이 여러 줄에 나오므로 한 번만 읽는다
        return notificationDeliveryRepository.findAllNotification(guardianId, caseId, status, recipientType, fromAt, toAt, PageRequest.of(0, 200)).stream()
                .map(delivery -> new FindAllNotificationResponseDto(delivery,
                        notificationAttemptRepository.findByNotificationIdOrderByAttemptNo(delivery.getNotificationId()).stream()
                                .map(AttemptResponseDto::new)
                                .toList(),
                        guardiansByElder.computeIfAbsent(delivery.getElder().getElderId(), this::guardianNames)))
                .toList();
    }

    /** 그 부모님과 지금 연결된 보호자들: "딸 A(daughter), 아들 B(son01)" */
    private String guardianNames(Long elderId) {
        return careLinkRepository.findByElder_ElderIdAndStatusOrderByCareLinkId(elderId, LinkStatus.ACTIVE).stream()
                .map(link -> link.getGuardian().getDisplayName() + "(" + link.getGuardian().getLoginId() + ")")
                .collect(Collectors.joining(", "));
    }
}
