package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.client.MessageSender;
import kr.ac.kopo.sumteo.constant.RecipientType;
import kr.ac.kopo.sumteo.constant.RequestSource;
import kr.ac.kopo.sumteo.constant.RiskAction;
import kr.ac.kopo.sumteo.constant.RiskType;
import kr.ac.kopo.sumteo.constant.SeverityCode;
import kr.ac.kopo.sumteo.dto.guidance.GenerateGuidanceCaseResponseDto;
import kr.ac.kopo.sumteo.dto.notification.RetryNotificationResponseDto;
import kr.ac.kopo.sumteo.dto.notification.SendNotificationResponseDto;
import kr.ac.kopo.sumteo.dto.risk.IngestRiskEventResponseDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 안내가 흘러가는 "순서"를 조립하는 곳. 판단과 DB 작업은 다른 Service 가 하고, 여기서는 차례대로 부르기만 한다.
 *
 *   특보 판정(RiskEventService) → 안내 만들기 → 안내마다 [준비 → 문장 → 발송 작업 저장 → 실제 발송]
 *
 * ★ 이 클래스에는 @Transactional 을 붙이지 않는다. 일부러다.
 *   - 아래에서 부르는 Service 메서드 하나하나가 각자 트랜잭션이다 (준비 = 1개, 발송 작업 저장 = 1개, 발송 시작 = 1개, 결과 기록 = 1개).
 *   - 여기까지 하나로 묶으면 부모님 한 분의 처리에서 난 오류가 다른 분들의 안내까지 전부 되돌려 버린다 (규칙 1: 독립 발송).
 *   - 바깥 서버를 부르는 두 곳 — LLM(문장 만들기)과 문자·알림 발송 — 은 트랜잭션과 트랜잭션 "사이"에서 한다.
 *     답이 몇 초씩 걸려도 그동안 DB 잠금과 연결을 잡고 있지 않는다.
 * 그래서 반복문 안에서 한 건이 실패하면 로그만 남기고 다음 건으로 넘어간다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GuidanceFlowService {

    private final RiskEventService riskEventService;
    private final GuidanceCaseService guidanceCaseService;
    private final NotificationService notificationService;
    private final MessageService messageService;
    private final MessageSender messageSender;
    private final WalkRouteService walkRouteService;
    private final RecommendationService recommendationService;

    // =====================================================================================
    // 특보가 들어왔을 때 (관리자 버튼 · 공공 API 조회 둘 다 여기로 모인다)
    // =====================================================================================
    public IngestRiskEventResponseDto ingestRisk(Long regionId, RiskType riskType, SeverityCode severity, boolean lifted, Long sourceRecordId) {
        IngestRiskEventResponseDto result = riskEventService.judge(regionId, riskType, severity, lifted, sourceRecordId);
        if (result.action() == RiskAction.ISSUED) {
            createAndProcess(result.riskEventId());
        } else if (result.action() == RiskAction.UPGRADED) {
            onUpgraded(result.riskEventId());
        } else if (result.action() == RiskAction.LIFTED) {
            onLifted(result.riskEventId());
        }
        return result;   // DUPLICATE · NOT_ACTIVE 는 아무것도 하지 않는다
    }

    /** 새 특보(또는 관리자의 "안내 다시 만들기"): 대상 부모님마다 안내를 만들고 바로 처리한다 */
    public GenerateGuidanceCaseResponseDto createAndProcess(Long riskEventId) {
        List<Long> caseIds = guidanceCaseService.createCases(riskEventId);
        for (Long caseId : caseIds) {
            processSafely(caseId, RequestSource.INITIAL);
        }
        return new GenerateGuidanceCaseResponseDto(caseIds, caseIds.size());
    }

    /** 격상: 진행 중인 안내를 새 버전으로 되돌려 다시 처리하고, 그 사이 새로 등록·동의한 부모님은 새 안내로 */
    private void onUpgraded(Long riskEventId) {
        for (Long caseId : guidanceCaseService.findOpenCaseIds(riskEventId)) {
            try {
                guidanceCaseService.resetForUpgrade(caseId);
                process(caseId, RequestSource.RISK_UPDATE);
            } catch (RuntimeException e) {
                log.error("[격상 재계산 실패] caseId={}", caseId, e);
            }
        }
        createAndProcess(riskEventId);
    }

    /** 해제: 진행 중인 안내마다 종료 안내를 보내고 닫는다 */
    private void onLifted(Long riskEventId) {
        for (Long caseId : guidanceCaseService.findOpenCaseIds(riskEventId)) {
            try {
                deliver(guidanceCaseService.prepareLifted(caseId));
            } catch (RuntimeException e) {
                log.error("[해제 처리 실패] caseId={}", caseId, e);
            }
        }
    }

    // =====================================================================================
    // 안내 1건 처리
    // =====================================================================================
    /** 1차 안내: 받을 사람 · 쉼터 추천을 준비해서 내보낸다. @return 새로 만든 발송 건수 */
    public int process(Long caseId, RequestSource requestSource) {
        warmWalks(caseId);
        return deliver(guidanceCaseService.prepareFirst(caseId, requestSource));
    }

    /**
     * 추천(트랜잭션) 전에, 집에서 가까운 쉼터들까지의 실제 길 시간을 미리 받아 둔다 — 바깥 API 라서 트랜잭션 밖인 여기서 부른다.
     * 추천은 받아 둔 값으로 "걸어서 20분 넘는 곳"을 뺀다. 못 받아도 안내는 직선거리 판정으로 그대로 나간다.
     */
    private void warmWalks(Long caseId) {
        try {
            GuidanceCaseService.WalkStart start = guidanceCaseService.walkStart(caseId);
            if (start != null) {
                walkRouteService.warm(start.lat(), start.lng(), recommendationService.near(start.lat(), start.lng(), start.riskType()));
            }
        } catch (RuntimeException e) {
            log.warn("[길 시간 미리 받기 실패] caseId={} {}", caseId, e.toString());
        }
    }

    /**
     * 준비된 알림(1차 · 2차 · 해제 공통)을 내보낸다.
     *   (가) 문장 만들기        — 트랜잭션 밖. LLM 을 부를 수 있다
     *   (나) 발송 작업 저장     — 트랜잭션 (GuidanceCaseService.enqueue)
     *   (다) 실제 발송          — 트랜잭션 밖 (sendAll)
     * 문장은 받는 쪽 종류(부모님 / 보호자)마다 한 번만 만든다 — 보호자가 두 명이어도 같은 문장이 간다.
     * @return 새로 만든 발송 건수
     */
    private int deliver(GuidanceCaseService.Prepared prepared) {
        if (prepared.isNone()) {
            return 0;
        }
        Map<RecipientType, MessageService.Message> made = new HashMap<>();   // 받는 쪽 종류 → 만든 문장
        List<MessageService.Message> messages = new ArrayList<>();           // 받을 사람과 같은 순서
        for (NotificationService.Recipient recipient : prepared.recipients()) {
            if (!made.containsKey(recipient.type())) {
                made.put(recipient.type(), messageService.compose(prepared.facts(), recipient.type(), prepared.type()));
            }
            messages.add(made.get(recipient.type()));
        }
        List<Long> notificationIds = guidanceCaseService.enqueue(prepared, messages);
        sendAll(notificationIds);
        return notificationIds.size();
    }

    private void processSafely(Long caseId, RequestSource requestSource) {
        try {
            process(caseId, requestSource);
        } catch (RuntimeException e) {
            log.error("[안내 처리 실패] caseId={}", caseId, e);   // 이 한 건만 실패. 다른 부모님 안내는 계속한다
        }
    }

    /** API 34. 관리자의 "빠진 수신자에게 다시 보내기": 안내 1건을 다시 처리한다. 이미 보낸 사람은 멱등키로 건너뛴다 */
    public SendNotificationResponseDto resend(Long caseId) {
        return new SendNotificationResponseDto(caseId, process(caseId, RequestSource.INITIAL));
    }

    // =====================================================================================
    // 실제 발송 (F10)
    // =====================================================================================
    /** 여러 건을 차례로. 한 건의 오류가 다음 건을 막지 않는다 (규칙 1) */
    public void sendAll(List<Long> notificationIds) {
        for (Long notificationId : notificationIds) {
            try {
                send(notificationId);
            } catch (RuntimeException e) {
                log.error("[발송 오류] notificationId={}", notificationId, e);
            }
        }
    }

    /**
     * 1건 발송 = 짧은 트랜잭션 2개 사이에 외부 호출 1번.
     *   (가) begin  : 시도 행 STARTED + 발송 SENDING      ← 커밋
     *   (나) 채널로 실제 발송 (DB 잠금 없음)
     *   (다) finish : 결과 SENT / FAILED / UNKNOWN 기록   ← 커밋
     * @return 보낸 결과. 보낼 필요가 없어 건너뛰었으면 null
     */
    public RetryNotificationResponseDto send(Long notificationId) {
        NotificationService.SendJob job = notificationService.begin(notificationId);
        if (job.isSkipped()) {
            return null;
        }
        MessageSender.Outcome outcome = messageSender.send(job.channel(), job.address(), job.title(), job.text());
        return notificationService.finish(job, outcome);
    }

    /** API 35. 관리자 수동 재시도: 실패(FAILED)한 것만, 횟수가 남아 있을 때 */
    public RetryNotificationResponseDto retry(Long notificationId) {
        notificationService.checkRetryable(notificationId);
        return send(notificationId);
    }

    // =====================================================================================
    // 스케줄러가 1분마다 부르는 일
    // =====================================================================================
    /** F12: 기준 시간(기본 30분) 동안 열지 않은 안내 → 보호자에게 2차 알림. @return 2차 알림을 보낸 안내 건수 */
    public int escalateUnopened() {
        int count = 0;
        for (Long caseId : guidanceCaseService.findEscalationTargetIds()) {
            try {
                if (deliver(guidanceCaseService.prepareEscalation(caseId)) > 0) {
                    count++;
                }
            } catch (RuntimeException e) {
                log.error("[2차 알림 실패] caseId={}", caseId, e);
            }
        }
        return count;
    }

    /** 규칙 2: 실패한 발송 중 횟수가 남은 것을 다시 보낸다. @return 다시 보낸 건수 */
    public int retryFailed() {
        List<Long> notificationIds = notificationService.findRetryTargetIds();
        sendAll(notificationIds);
        return notificationIds.size();
    }

    /** 규칙 2: 보내는 도중 서버가 꺼져 "보내는 중"으로 멈춘 발송을 결과 불명으로 정리한다. @return 정리한 건수 */
    public int closeStuckSending() {
        List<Long> notificationIds = notificationService.findStuckSendingIds();
        for (Long notificationId : notificationIds) {
            try {
                notificationService.markUnknown(notificationId);
            } catch (RuntimeException e) {
                log.error("[멈춘 발송 정리 실패] notificationId={}", notificationId, e);
            }
        }
        return notificationIds.size();
    }

    /** 링크 유효 시간이 지난 안내를 닫는다. @return 닫은 건수 */
    public int expireCases() {
        List<Long> caseIds = guidanceCaseService.findExpiredIds();
        for (Long caseId : caseIds) {
            try {
                guidanceCaseService.expire(caseId);
            } catch (RuntimeException e) {
                log.error("[만료 처리 실패] caseId={}", caseId, e);
            }
        }
        return caseIds.size();
    }
}
