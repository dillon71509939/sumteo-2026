-- 숨터 핵심 쿼리 8개 (노션 11-5 와 같은 번호). 코드는 JPA(Repository·JPQL)로 같은 일을 한다. 아래 SQL 은 DBeaver 에서 직접 돌려 보며 이해하기 위한 것이고, 대응하는 Java 위치는 각 주석의 [ ] 참고.
USE sumteo;

-- Q1. 대상 어르신 조회 (F6) — 특보 지역(시 단위면 하위 군·구 포함)에 등록되고 동의한 어르신   [ElderProfileRepository.findGuidanceTargets ← GuidanceCaseService.createCases]
SET @risk_event_id = 1;
SELECT e.elder_id, e.display_name, e.region_revision, r.region_name
FROM risk_event ev
JOIN region tr ON tr.region_id = ev.region_id
JOIN region r  ON r.region_id = tr.region_id OR r.parent_region_id = tr.region_id
JOIN elder_profile e ON e.registered_region_id = r.region_id
WHERE ev.risk_event_id = @risk_event_id AND e.consent_sms = TRUE;

-- Q2. 쉼터 선택 (F7) — 등록 위치 기준 하버사인 직선거리, 반경 360m, 지금 열림, 회원제 아님, 가까운 순 3곳   [RecommendationService.run]
--     (코드는 Java 에서 거리 계산 후 판정 사유를 candidate_evaluation 에 기록한다. 아래는 같은 조건을 SQL 로 본 것)
SET @lat = 37.4476, @lng = 126.7314, @day = 'WEEKDAY', @now = CURTIME();
SELECT s.shelter_id, s.shelter_name, s.eligibility_code,
       ROUND(6371000 * 2 * ASIN(SQRT(POW(SIN(RADIANS(s.latitude - @lat)/2),2) + COS(RADIANS(@lat))*COS(RADIANS(s.latitude))*POW(SIN(RADIANS(s.longitude - @lng)/2),2)))) AS distance_m,
       ss.opens_at, ss.closes_at
FROM shelter s
LEFT JOIN shelter_schedule ss ON ss.shelter_id = s.shelter_id AND ss.is_current = TRUE AND ss.day_code = @day AND ss.condition_code = 'NORMAL' AND ss.validation_status = 'OK'
WHERE s.is_active = TRUE AND s.shelter_type = 'HEAT' AND s.coordinate_status = 'VERIFIED'
HAVING distance_m <= 360 AND s.eligibility_code = 'OPEN' AND ss.opens_at <= @now AND @now < ss.closes_at
ORDER BY distance_m LIMIT 3;

-- Q3. 발송 행 생성 (F10, 규칙 1·7·8) — 어르신 SMS 1건 + 활성 보호자별 PUSH 1건. 멱등키로 중복 방지   [NotificationService.due · enqueue]
SET @case_id = 1, @rev = 1;
INSERT INTO notification_delivery (case_id, elder_id, care_link_id, recipient_type, channel_code, notification_type, message_snapshot, message_origin, event_revision, idempotency_key)
SELECT gc.case_id, gc.elder_id, NULL, 'ELDER', 'SMS', 'FIRST', '(문안)', 'RULE', @rev, CONCAT(gc.case_id,':',@rev,':ELDER:',gc.elder_id,':FIRST')
FROM guidance_case gc JOIN elder_profile e ON e.elder_id = gc.elder_id
WHERE gc.case_id = @case_id AND e.consent_sms = TRUE
  AND NOT EXISTS (SELECT 1 FROM notification_delivery d WHERE d.idempotency_key = CONCAT(gc.case_id,':',@rev,':ELDER:',gc.elder_id,':FIRST'));
INSERT INTO notification_delivery (case_id, elder_id, care_link_id, recipient_type, channel_code, notification_type, message_snapshot, message_origin, event_revision, idempotency_key)
SELECT gc.case_id, gc.elder_id, cl.care_link_id, 'GUARDIAN', 'PUSH', 'FIRST', '(문안)', 'RULE', @rev, CONCAT(gc.case_id,':',@rev,':GUARDIAN:',cl.guardian_id,':FIRST')
FROM guidance_case gc JOIN care_link cl ON cl.elder_id = gc.elder_id AND cl.status_code = 'ACTIVE'
WHERE gc.case_id = @case_id
  AND NOT EXISTS (SELECT 1 FROM notification_delivery d WHERE d.idempotency_key = CONCAT(gc.case_id,':',@rev,':GUARDIAN:',cl.guardian_id,':FIRST'));

-- Q4. 30분 미열람 조회 (F12, 규칙 4) — 1분마다   [GuidanceCaseRepository.findEscalationTargetIds ← GuidanceFlowService.escalateUnopened]
SELECT gc.case_id, gc.elder_id, gc.sent_at
FROM guidance_case gc
JOIN risk_event ev ON ev.risk_event_id = gc.risk_event_id
JOIN elder_profile e ON e.elder_id = gc.elder_id
WHERE gc.case_status = 'SENT' AND gc.sent_at <= NOW() - INTERVAL 30 MINUTE
  AND gc.opened_at IS NULL AND gc.escalated_at IS NULL
  AND ev.status_code = 'ACTIVE' AND e.consent_sms = TRUE;

-- Q5. 토큰으로 안내 건 조회 (F11) — 문자 링크 /w/{token}, DB 에는 SHA-256 해시만   [GuidanceCaseRepository.findByWebTokenHashForUpdate ← WebGuidanceService.open]
SET @token = '(문자에 들어간 토큰 원문)';
SELECT gc.* FROM guidance_case gc WHERE gc.web_token_hash = SHA2(@token, 256);
UPDATE guidance_case SET opened_at = NOW(), case_status = IF(case_status = 'SENT', 'OPENED', case_status)
WHERE web_token_hash = SHA2(@token, 256) AND opened_at IS NULL AND case_status <> 'CLOSED';
UPDATE notification_delivery SET status_code = 'CANCELLED'
WHERE case_id = @case_id AND notification_type = 'ESCALATION' AND status_code IN ('PENDING','FAILED');

-- Q6. 격상 (F9, 규칙 5) — 같은 안내 건 재평가: 버전 갱신 + 시각 초기화 + CREATED, 이전 버전 대기 취소   [GuidanceCaseService.resetForUpgrade]
UPDATE risk_event SET severity_code = 'WARNING', revision = revision + 1 WHERE risk_event_id = @risk_event_id;
UPDATE notification_delivery SET status_code = 'CANCELLED' WHERE case_id IN (SELECT case_id FROM guidance_case WHERE risk_event_id = @risk_event_id) AND status_code IN ('PENDING','FAILED');
UPDATE guidance_case gc JOIN risk_event ev ON ev.risk_event_id = gc.risk_event_id
SET gc.risk_revision = ev.revision, gc.case_status = 'CREATED', gc.sent_at = NULL, gc.opened_at = NULL, gc.escalated_at = NULL
WHERE gc.risk_event_id = @risk_event_id AND gc.case_status <> 'CLOSED';

-- Q7. LLM 추적 (규칙 11) — 어느 안내 문장이 어떤 LLM 실행에서 나왔고 원문 대조를 통과했는지   [AdminService.findAllLlmExecution]
SELECT d.notification_id, d.recipient_type, d.message_origin, x.use_case, x.model_name, x.format_check, x.fact_check, x.fail_reason, x.fallback_applied, x.latency_ms
FROM notification_delivery d LEFT JOIN llm_execution x ON x.llm_execution_id = d.llm_execution_id
WHERE d.case_id = @case_id;

-- Q8. 관리자 리포트 (F13) — 정상/제외 건수, 발송 성공률, 열람률, 2차 알림 건수   [AdminService.findDashboard]
SELECT (SELECT COUNT(*) FROM source_record WHERE validation_status = 'OK')       AS src_ok,
       (SELECT COUNT(*) FROM source_record WHERE validation_status = 'REVIEW')   AS src_review,
       (SELECT COUNT(*) FROM source_record WHERE validation_status = 'REJECTED') AS src_rejected,
       (SELECT ROUND(100 * SUM(status_code='SENT') / NULLIF(SUM(status_code IN ('SENT','FAILED','UNKNOWN')),0), 1) FROM notification_delivery) AS send_success_pct,
       (SELECT ROUND(100 * SUM(opened_at IS NOT NULL) / NULLIF(SUM(sent_at IS NOT NULL),0), 1) FROM guidance_case) AS open_rate_pct,
       (SELECT COUNT(*) FROM notification_delivery WHERE notification_type = 'ESCALATION') AS escalation_count;
