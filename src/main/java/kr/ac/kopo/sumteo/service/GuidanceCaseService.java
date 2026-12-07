package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.constant.CaseStatus;
import kr.ac.kopo.sumteo.constant.CloseReason;
import kr.ac.kopo.sumteo.constant.DeliveryStatus;
import kr.ac.kopo.sumteo.constant.GuidanceMode;
import kr.ac.kopo.sumteo.constant.LocationSource;
import kr.ac.kopo.sumteo.constant.NotificationType;
import kr.ac.kopo.sumteo.constant.RecipientType;
import kr.ac.kopo.sumteo.constant.RequestSource;
import kr.ac.kopo.sumteo.constant.RiskType;
import kr.ac.kopo.sumteo.constant.SeverityCode;
import kr.ac.kopo.sumteo.domain.ElderProfile;
import kr.ac.kopo.sumteo.domain.GuidanceCase;
import kr.ac.kopo.sumteo.domain.RecommendationRun;
import kr.ac.kopo.sumteo.domain.RiskEvent;
import kr.ac.kopo.sumteo.dto.guidance.DeliverySummaryResponseDto;
import kr.ac.kopo.sumteo.dto.guidance.FindAllGuidanceCaseResponseDto;
import kr.ac.kopo.sumteo.dto.guidance.FindOneGuidanceCaseResponseDto;
import kr.ac.kopo.sumteo.dto.recommendation.FindOneRecommendationResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.GuidanceException;
import kr.ac.kopo.sumteo.error.exception.RiskException;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.jwt.WebLinkTokenUtil;
import kr.ac.kopo.sumteo.repository.ElderProfileRepository;
import kr.ac.kopo.sumteo.repository.GuidanceCaseRepository;
import kr.ac.kopo.sumteo.repository.NotificationAttemptRepository;
import kr.ac.kopo.sumteo.repository.NotificationDeliveryRepository;
import kr.ac.kopo.sumteo.repository.RecommendationRunRepository;
import kr.ac.kopo.sumteo.repository.RiskEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 안내 건(guidance_case, #11)의 한살이를 맡는다. 숨터의 중심 클래스.
 *
 *   CREATED ──(부모님 문자 접수)──▶ SENT ──(링크 열람)──▶ OPENED
 *                                   │
 *                                   └──(미열람, 기본 30분)──▶ ESCALATED      어느 상태에서든 종료 사유가 생기면 ──▶ CLOSED
 *
 * 이 클래스의 메서드 하나 = 트랜잭션 하나 = "안내 1건을 한 단계 진행" 이다.
 *   createCases        F6   특보 → 대상 부모님마다 안내 1건
 *   prepareFirst       F7   1차 안내 준비: 받을 사람 + 쉼터 추천
 *   prepareEscalation  F12  미열람 2차 알림 준비: 받을 보호자
 *   prepareLifted      F9   해제: 대기 알림 취소 + 안내 닫기 + 해제 안내를 받을 사람
 *   enqueue            F10  준비된 것 + 다 만든 문장 → 발송 작업 저장
 *   resetForUpgrade    F9   격상 → 같은 안내를 처음 상태로
 *
 * 알림 한 번은 세 걸음으로 나간다. 가운데 걸음(LLM · 문자 발송)은 바깥 서버를 부르므로 트랜잭션 밖에서 한다.
 *   ① prepare…()  [트랜잭션]  누구에게 · 어떤 사실로 보낼지 정한다            → Prepared 를 돌려준다
 *   ② 문장 만들기 [밖]        MessageService.compose()  (LLM 을 부를 수 있다)   ← GuidanceFlowService 가 한다
 *   ③ enqueue()   [트랜잭션]  그 사이 바뀐 것이 없는지 다시 확인하고 발송 작업을 저장한다
 * 실제로 내보내는 것도 GuidanceFlowService 가 트랜잭션이 끝난 뒤에 한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GuidanceCaseService {

    /**
     * "준비된 알림": 어느 안내의 · 어떤 종류 알림을 · 어떤 사실로 · 누구에게 보낼지.
     * prepare…() 가 만들어 돌려주고, 문장이 다 만들어지면 enqueue() 가 다시 받는다.
     * 엔티티가 아니라 값(번호 · 글자)만 담는다 — 트랜잭션 밖으로 나가는 묶음이기 때문이다.
     * riskRevision = 준비할 때의 특보 버전. enqueue() 에서 달라져 있으면(그 사이 격상) 버린다.
     */
    public record Prepared(Long caseId, int riskRevision, NotificationType type, MessageService.Facts facts,
                           List<NotificationService.Recipient> recipients) {
        static Prepared none() {
            return new Prepared(null, 0, null, null, List.of());
        }

        /** 보낼 것이 없다 (이미 닫힌 안내 · 받을 사람 없음 · 조건이 바뀜) */
        public boolean isNone() {
            return caseId == null;
        }
    }

    private final GuidanceCaseRepository guidanceCaseRepository;
    private final RiskEventRepository riskEventRepository;
    private final ElderProfileRepository elderProfileRepository;
    private final RecommendationRunRepository recommendationRunRepository;
    private final NotificationDeliveryRepository notificationDeliveryRepository;
    private final NotificationAttemptRepository notificationAttemptRepository;
    private final RecommendationService recommendationService;
    private final NotificationService notificationService;
    private final CareLinkService careLinkService;
    private final WebLinkTokenUtil webLinkTokenUtil;
    private final WalkRouteService walkRouteService;

    @Value("${sumteo.guidance.link-hours}")
    private int linkHours;
    @Value("${sumteo.guidance.escalate-minutes}")
    private int escalateMinutes;

    // =====================================================================================
    // F6. 대상 찾기 · 안내 만들기
    // =====================================================================================
    /**
     * 특보 1건 → 그 지역에 등록되고 문자에 동의한 부모님마다 안내 1건(CREATED)을 만든다.
     * 이미 이 특보로 만든 안내가 있거나, 같은 종류의 다른 특보로 진행 중인 안내가 있으면 건너뛴다.
     * @return 새로 만든 안내 번호들
     */
    @Transactional
    public List<Long> createCases(Long riskEventId) {
        RiskEvent riskEvent = riskEventRepository.findById(riskEventId)
                .orElseThrow(() -> new RiskException(ErrorCode.NOT_FOUND_RISK_EVENT));
        if (!riskEvent.isActive()) {
            return List.of();
        }
        GuidanceMode mode = riskEvent.getRiskType().hasShelter() ? GuidanceMode.SHELTER : GuidanceMode.CAUTION;

        List<Long> created = new ArrayList<>();
        for (ElderProfile elder : elderProfileRepository.findGuidanceTargets(riskEvent.getRegion().getRegionId())) {
            if (guidanceCaseRepository.existsByElder_ElderIdAndRiskEvent_RiskEventIdAndRegionRevision(
                    elder.getElderId(), riskEventId, elder.getRegionRevision())) {
                continue;
            }
            if (guidanceCaseRepository.existsOpenCaseOfType(elder.getElderId(), riskEvent.getRiskType())) {
                continue;
            }
            String token = webLinkTokenUtil.createToken(elder.getElderId(), riskEventId, elder.getRegionRevision());
            GuidanceCase guidanceCase = GuidanceCase.builder()
                    .elder(elder)
                    .riskEvent(riskEvent)
                    .regionRevision(elder.getRegionRevision())
                    .riskRevision(riskEvent.getRevision())
                    .caseStatus(CaseStatus.CREATED)
                    .mode(mode)
                    .webTokenHash(WebLinkTokenUtil.hash(token))
                    .expiresAt(LocalDateTime.now().plusHours(linkHours))
                    .build();
            guidanceCaseRepository.save(guidanceCase);
            created.add(guidanceCase.getCaseId());
        }
        return created;
    }

    // =====================================================================================
    // ① 준비 — 누구에게 · 어떤 사실로 (트랜잭션)
    // =====================================================================================
    /**
     * F7. 1차 안내 준비: ① 받을 사람 확인 → ② 쉼터 추천.
     * 같은 안내·같은 특보 버전으로 다시 불러도(관리자 재발송) 이미 보낸 사람은 받을 사람에서 빠진다 (멱등키).
     * @param requestSource INITIAL(최초) / RISK_UPDATE(격상 재계산)
     */
    @Transactional
    public Prepared prepareFirst(Long caseId, RequestSource requestSource) {
        GuidanceCase guidanceCase = findForUpdate(caseId);
        if (guidanceCase.isClosed()) {
            return Prepared.none();
        }
        // ① 누구에게
        List<NotificationService.Recipient> recipients = notificationService.due(guidanceCase, NotificationType.FIRST, true);
        if (recipients.isEmpty()) {
            return Prepared.none();
        }
        RiskEvent riskEvent = guidanceCase.getRiskEvent();
        ElderProfile elder = guidanceCase.getElder();

        // ② 쉼터 추천: 폭염·한파(SHELTER)이고 집 위치가 등록돼 있을 때만
        Long runId = null;
        List<RecommendationService.Selected> selected = List.of();
        if (guidanceCase.getMode() == GuidanceMode.SHELTER && elder.hasLocation()) {
            RecommendationService.Result result = recommendationService.run(elder.getElderId(), caseId, elder.getRegion().getRegionId(),
                    requestSource, LocationSource.REGISTERED,
                    elder.getRegisteredLat().doubleValue(), elder.getRegisteredLng().doubleValue(), null,
                    riskEvent.getRevision(), riskEvent.getRiskType(), riskEvent.getSeverityCode() == SeverityCode.WARNING);
            runId = result.run().getRunId();
            selected = result.selected();
        }
        // 링크 토큰은 안내 건마다 고정값이다 (같은 재료로 다시 만들면 같은 글자가 나온다). DB 에는 해시만 있어서 여기서 다시 만든다
        String token = webLinkTokenUtil.createToken(elder.getElderId(), riskEvent.getRiskEventId(), guidanceCase.getRegionRevision());
        return new Prepared(caseId, guidanceCase.getRiskRevision(), NotificationType.FIRST,
                facts(guidanceCase, runId, selected, token), recipients);
    }

    /** 안내 1건의 추천 출발 좌표(등록된 집 위치)와 위험 종류. 쉼터 안내가 아니거나 집 위치가 없으면 null */
    public record WalkStart(double lat, double lng, RiskType riskType) {
    }

    @Transactional(readOnly = true)
    public WalkStart walkStart(Long caseId) {
        GuidanceCase guidanceCase = guidanceCaseRepository.findById(caseId).orElse(null);
        if (guidanceCase == null || guidanceCase.getMode() != GuidanceMode.SHELTER || !guidanceCase.getElder().hasLocation()) {
            return null;
        }
        ElderProfile elder = guidanceCase.getElder();
        return new WalkStart(elder.getRegisteredLat().doubleValue(), elder.getRegisteredLng().doubleValue(), guidanceCase.getRiskEvent().getRiskType());
    }

    /** F12 대상: 문자가 접수된 지 기준 시간(설정 escalate-minutes, 기본 30분)이 지났는데 아직 열지 않은 안내 번호들 */
    public List<Long> findEscalationTargetIds() {
        return guidanceCaseRepository.findEscalationTargetIds(LocalDateTime.now().minusMinutes(escalateMinutes));
    }

    /**
     * F12. 2차 알림 준비 (규칙 4): 받을 사람은 보호자뿐이다.
     * 잠근 뒤 조건을 다시 확인한다 — 대상을 찾은 뒤 잠그기 전 사이에 부모님이 링크를 열었을 수 있다.
     * 보호자가 0명이어도 Prepared 를 돌려준다 → enqueue() 가 ESCALATED 로 바꿔, 같은 안내를 1분마다 다시 보지 않게 한다.
     */
    @Transactional
    public Prepared prepareEscalation(Long caseId) {
        GuidanceCase guidanceCase = findForUpdate(caseId);
        if (!needsEscalation(guidanceCase)) {
            return Prepared.none();
        }
        return new Prepared(caseId, guidanceCase.getRiskRevision(), NotificationType.ESCALATION,
                facts(guidanceCase, null, List.of(), null),
                notificationService.due(guidanceCase, NotificationType.ESCALATION, false));
    }

    private static boolean needsEscalation(GuidanceCase guidanceCase) {
        return guidanceCase.getCaseStatus() == CaseStatus.SENT && guidanceCase.getOpenedAt() == null && guidanceCase.getEscalatedAt() == null;
    }

    /**
     * F9. 해제 (규칙 6): 아직 나가지 않은 대기 알림을 취소하고, 안내를 닫고(LIFTED), 해제 안내를 받을 사람을 정한다.
     *  - 보호자: 활성 연결 전원에게
     *  - 부모님: 1차 문자를 실제로 받은 경우에만 (받은 적 없는 분께 "해제됐다"는 문자는 혼란만 준다)
     * 닫는 것을 이 걸음에서 먼저 한다 — 해제 안내를 보내다 문제가 생겨도, 해제된 특보의 안내가 열린 채 남아
     * 2차 알림이 나가는 일은 없어야 하기 때문이다.
     */
    @Transactional
    public Prepared prepareLifted(Long caseId) {
        GuidanceCase guidanceCase = findForUpdate(caseId);
        if (guidanceCase.isClosed()) {
            return Prepared.none();
        }
        notificationService.cancelWaiting(caseId, null);
        boolean elderGotFirst = notificationDeliveryRepository.existsByGuidanceCase_CaseIdAndRecipientTypeAndNotificationTypeAndStatus(
                caseId, RecipientType.ELDER, NotificationType.FIRST, DeliveryStatus.SENT);
        List<NotificationService.Recipient> recipients = notificationService.due(guidanceCase, NotificationType.LIFTED, elderGotFirst);
        guidanceCase.close(CloseReason.LIFTED, LocalDateTime.now());   // → CLOSED
        return new Prepared(caseId, guidanceCase.getRiskRevision(), NotificationType.LIFTED,
                facts(guidanceCase, null, List.of(), null), recipients);
    }

    /** 안내 1건에서 문장에 쓸 값만 꺼낸다. located = 추천을 돌렸는가(집 위치가 있었는가) */
    private static MessageService.Facts facts(GuidanceCase guidanceCase, Long runId, List<RecommendationService.Selected> selected, String token) {
        RiskEvent riskEvent = guidanceCase.getRiskEvent();
        return new MessageService.Facts(guidanceCase.getCaseId(), runId, riskEvent.getRiskType(), riskEvent.getSeverityCode(), guidanceCase.getMode(),
                riskEvent.getRegion().getRegionName(), guidanceCase.getElder().getDisplayName(), selected, runId != null, token);
    }

    /** API 33(안내문 미리보기)용: 이 안내의 가장 최근 추천으로 문장에 쓸 값만 읽는다. 아무것도 바꾸지 않는다 */
    public MessageService.Facts findFacts(Long caseId) {
        GuidanceCase guidanceCase = guidanceCaseRepository.findById(caseId)
                .orElseThrow(() -> new GuidanceException(ErrorCode.NOT_FOUND_GUIDANCE_CASE));
        RecommendationRun run = recommendationRunRepository.findFirstByCaseIdOrderByRunIdDesc(caseId).orElse(null);
        List<RecommendationService.Selected> selected = run == null ? List.of() : recommendationService.selectedOf(run);
        return facts(guidanceCase, run == null ? null : run.getRunId(), selected, "미리보기-토큰");
    }

    // =====================================================================================
    // ③ 발송 작업 저장 (트랜잭션) — ②(문장 만들기)는 GuidanceFlowService.deliver() 에 있다
    // =====================================================================================
    /**
     * 준비된 알림과 다 만든 문장을 받아 발송 작업(notification_delivery, PENDING)으로 저장한다.
     * 문장을 만드는 동안에는 잠금이 풀려 있었으므로, 다시 잠근 뒤 "아직도 보내야 하는가"를 한 번 더 확인한다.
     *   - 1차 안내인데 그 사이 안내가 닫혔다 (해제 · 동의 철회 · 만료)   → 보내지 않는다
     *   - 2차 알림인데 그 사이 부모님이 링크를 열었거나 안내가 닫혔다     → 보내지 않는다
     *   - 그 사이 특보가 격상됐다 (특보 버전이 달라짐)                    → 보내지 않는다 (격상 처리가 새 버전으로 다시 준비한다)
     * @param messages recipients 와 같은 순서의 문장
     * @return 새로 만든 발송 작업 번호들
     */
    @Transactional
    public List<Long> enqueue(Prepared prepared, List<MessageService.Message> messages) {
        GuidanceCase guidanceCase = findForUpdate(prepared.caseId());
        NotificationType type = prepared.type();
        boolean stillNeeded = switch (type) {
            case FIRST -> !guidanceCase.isClosed();
            case ESCALATION -> needsEscalation(guidanceCase);
            case LIFTED -> guidanceCase.getCloseReason() == CloseReason.LIFTED;   // prepareLifted 가 닫아 둔 그 안내
        };
        if (!stillNeeded || guidanceCase.getRiskRevision() != prepared.riskRevision()) {
            return List.of();
        }

        LocalDateTime now = LocalDateTime.now();
        List<Long> notificationIds = new ArrayList<>();
        for (int i = 0; i < prepared.recipients().size(); i++) {
            NotificationService.Recipient recipient = prepared.recipients().get(i);
            Long notificationId = notificationService.enqueue(guidanceCase, prepared.facts().runId(), type, recipient, messages.get(i));
            if (notificationId == null) {
                continue;   // 같은 알림이 이미 있다 (같은 요청이 동시에 두 번 들어온 경우)
            }
            notificationIds.add(notificationId);
            if (type == NotificationType.FIRST && recipient.type() == RecipientType.ELDER) {
                guidanceCase.extendLink(now.plusHours(linkHours));   // 새 문자를 보낼 때마다 링크 유효 시간을 다시 24시간으로
            }
        }
        if (type == NotificationType.ESCALATION) {
            guidanceCase.markEscalated(now);   // SENT → ESCALATED (2차 알림은 안내 1건에 한 번. 받을 보호자가 0명이어도 표시한다)
        }
        return notificationIds;
    }

    // =====================================================================================
    // F9. 격상 재계산 (규칙 5)
    // =====================================================================================
    /** 그 특보로 진행 중인 안내 번호들 */
    public List<Long> findOpenCaseIds(Long riskEventId) {
        return guidanceCaseRepository.findByRiskEvent_RiskEventIdAndCaseStatusNot(riskEventId, CaseStatus.CLOSED).stream()
                .map(GuidanceCase::getCaseId)
                .toList();
    }

    /**
     * 격상: 새 안내를 만들지 않고 "같은 건을 다시 평가"한다.
     * 이전 버전의 대기 알림은 취소하고(이미 나간 이력은 그대로), 특보 버전을 올리고 CREATED 로 되돌린다
     * → 새 문자가 접수되는 순간부터 2차 알림까지의 시간을 다시 잰다.
     */
    @Transactional
    public void resetForUpgrade(Long caseId) {
        GuidanceCase guidanceCase = findForUpdate(caseId);
        if (guidanceCase.isClosed()) {
            return;
        }
        notificationService.cancelWaiting(caseId, null);
        guidanceCase.resetForUpgrade(guidanceCase.getRiskEvent().getRevision());
    }

    // =====================================================================================
    // 그 밖의 종료 (규칙 6): 동의 철회 · 지역 변경 · 만료
    // =====================================================================================
    /** 부모님의 진행 중 안내를 모두 닫는다. 대기 알림은 취소하고, 종료 문자는 보내지 않는다 */
    @Transactional
    public void closeOpenCasesOfElder(Long elderId, CloseReason reason) {
        for (GuidanceCase guidanceCase : guidanceCaseRepository.findByElder_ElderIdAndCaseStatusNot(elderId, CaseStatus.CLOSED)) {
            notificationService.cancelWaiting(guidanceCase.getCaseId(), null);
            guidanceCase.close(reason, LocalDateTime.now());
        }
    }

    public List<Long> findExpiredIds() {
        return guidanceCaseRepository.findExpiredIds(LocalDateTime.now());
    }

    /** 링크 유효 시간(기본 24시간)이 지난 안내를 EXPIRED 로 닫는다 */
    @Transactional
    public void expire(Long caseId) {
        GuidanceCase guidanceCase = findForUpdate(caseId);
        if (guidanceCase.isClosed()) {
            return;
        }
        notificationService.cancelWaiting(caseId, null);
        guidanceCase.close(CloseReason.EXPIRED, LocalDateTime.now());
    }

    // =====================================================================================
    // API 29 · 30: 화면용 조회
    // =====================================================================================
    /** 안내 목록 (최근 100건). 관리자는 전체, 보호자는 자기 부모님 것만 */
    public List<FindAllGuidanceCaseResponseDto> findAllGuidanceCase(JwtPrincipal loginUser) {
        Long guardianId = loginUser.isAdmin() ? null : loginUser.getUserId();
        return guidanceCaseRepository.findAllGuidanceCase(guardianId, PageRequest.of(0, 100)).stream()
                .map(FindAllGuidanceCaseResponseDto::new)
                .toList();
    }

    /** 안내 상세: 상태 + 가장 최근 추천(후보와 빠진 이유) + 보낸 알림 */
    public FindOneGuidanceCaseResponseDto findOne(JwtPrincipal loginUser, Long caseId) {
        GuidanceCase guidanceCase = guidanceCaseRepository.findById(caseId)
                .orElseThrow(() -> new GuidanceException(ErrorCode.NOT_FOUND_GUIDANCE_CASE));
        careLinkService.checkAccess(loginUser, guidanceCase.getElder().getElderId());

        RecommendationRun run = recommendationRunRepository.findFirstByCaseIdOrderByRunIdDesc(caseId).orElse(null);
        FindOneRecommendationResponseDto recommendation = run == null ? null
                : new FindOneRecommendationResponseDto(run, recommendationService.candidatesOf(run));
        // 집 위치 기준 추천이면 "걸어서 몇 분"의 출발점을 부모님 화면과 같게 (등록된 집 위치) 맞춰 둔다. 메모리에만 둔다
        ElderProfile elder = guidanceCase.getElder();
        if (run != null && run.getLocationSource() == LocationSource.REGISTERED && elder.getRegisteredLat() != null && elder.getRegisteredLng() != null) {
            walkRouteService.rememberIfAbsent(run.getRunId(), elder.getRegisteredLat().doubleValue(), elder.getRegisteredLng().doubleValue());
        }
        List<DeliverySummaryResponseDto> deliveries = notificationDeliveryRepository.findByGuidanceCase_CaseIdOrderByNotificationId(caseId).stream()
                .map(delivery -> new DeliverySummaryResponseDto(delivery,
                        notificationAttemptRepository.countByNotificationId(delivery.getNotificationId())))
                .toList();
        return new FindOneGuidanceCaseResponseDto(guidanceCase, recommendation, deliveries);
    }

    private GuidanceCase findForUpdate(Long caseId) {
        return guidanceCaseRepository.findByIdForUpdate(caseId)
                .orElseThrow(() -> new GuidanceException(ErrorCode.NOT_FOUND_GUIDANCE_CASE));
    }
}
