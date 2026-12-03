-- ② sumteo DB 에서 실행합니다 (DBeaver: localhost · 3306 · Database=sumteo · root).
--    처음부터 다시 만들 때도 이 파일을 그대로 실행하면 됩니다 (DROP 후 CREATE). 그 다음 02_seed.sql.
--    아래 CREATE TABLE 부터 끝까지는 10/22 에 제출한 DDL v6.7 그대로입니다 (한 글자도 바꾸지 않음).
USE sumteo;
SET NAMES utf8mb4;   -- 한글이 깨지지 않게 (Docker 로 자동 실행될 때도)

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS app_user;
DROP TABLE IF EXISTS region;
DROP TABLE IF EXISTS elder_profile;
DROP TABLE IF EXISTS care_link;
DROP TABLE IF EXISTS source_record;
DROP TABLE IF EXISTS shelter;
DROP TABLE IF EXISTS llm_execution;
DROP TABLE IF EXISTS shelter_schedule;
DROP TABLE IF EXISTS source_header_map;
DROP TABLE IF EXISTS risk_event;
DROP TABLE IF EXISTS guidance_case;
DROP TABLE IF EXISTS recommendation_run;
DROP TABLE IF EXISTS candidate_evaluation;
DROP TABLE IF EXISTS notification_delivery;
DROP TABLE IF EXISTS notification_attempt;
SET FOREIGN_KEY_CHECKS = 1;

-- 숨터 DDL v6.7 (통합 최종) · 2026-10-22 · MySQL 8.0.16+ / InnoDB / utf8mb4
-- v6.6 → v6.7: #13 CHECK에 rank_no IS NOT NULL 추가(MySQL CHECK는 결과 UNKNOWN을 통과시키므로 SELECTED+NULL 순위가 새던 구멍 보완)
--   · 규칙 3에 시연 모드(MOCK 완료 시각) 기준 명시 · 규칙 9 좌표 주석 표현 완화. 테이블·칸·FK 변경 없음
-- v6.5 → v6.6 요약: 기획안에 근거 없는 테이블·칸 정리 — #05 region_source_map 삭제(결번, region의 kma_area_code·air_station_id가 역할 대체)
--   · #03 row_version 삭제 · #11 risk_snapshot 삭제 · #12 requested_by 삭제 + request_source에서 GUARDIAN 제거
--   · #13 evidence_snapshot·source_record_id 삭제(판정 근거는 reason_codes, 원문은 shelter→source_record로 추적)
--   · 15 테이블 · 29 FK · CHECK 10개. 기획안 기능 문장 변경 없음
-- v6.1 → v6.5 요약: InnoDB·utf8mb4 명시 · #03 등록 좌표 registered_lat/lng + 쌍·범위 CHECK · #06 UQ에 dataset_code
--   · #07 coordinate_status 기본 SUSPECT · #11 web_token_hash 인덱스 · #12 조회 좌표 쌍·범위 CHECK
--   · #13 UNIQUE(run_id, rank_no) + SELECTED만 1~3위 CHECK · #14 recipient_type ELDER/GUARDIAN + 수신자·채널 CHECK,
--     상태 SENDING/UNKNOWN/CANCELLED, idempotency_key 191 · #15 STARTED/UNKNOWN, attempt_no>=1 · 운영 규칙 11개
-- 15 테이블 · 29 FK. 초대·자연어 명령 테이블 없음.
-- 그룹: A 가족(#01~#03)  B 원천·지역(#04, #06 — #05 결번)  C 쉼터·운영조건(#07~#09)  D 위험·추천·발송(#10~#15)  E LLM(#16)

-- ===== A. 가족 =====
CREATE TABLE app_user (                                   -- #01 회원·보호자 (주사용자)
  user_id        BIGINT PRIMARY KEY AUTO_INCREMENT,
  login_id       VARCHAR(50)  NOT NULL UNIQUE,
  password_hash  VARCHAR(255) NOT NULL,
  display_name   VARCHAR(50)  NOT NULL,
  phone          VARCHAR(20),
  role_code      ENUM('GUARDIAN','ADMIN') NOT NULL DEFAULT 'GUARDIAN',
  push_token     VARCHAR(255),
  created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE region (                                     -- #04 기준 지역 (먼저 생성: elder가 참조)
  region_id        BIGINT PRIMARY KEY AUTO_INCREMENT,
  parent_region_id BIGINT NULL,
  region_code      VARCHAR(20) NOT NULL UNIQUE,            -- 행정구역 코드
  region_name      VARCHAR(60) NOT NULL,
  kma_area_code    VARCHAR(20),                            -- 기상청 특보구역
  air_station_id   VARCHAR(30),                            -- 에어코리아 측정소
  FOREIGN KEY (parent_region_id) REFERENCES region(region_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE elder_profile (                              -- #03 부모님 (피보호자, 계정 없음)
  elder_id             BIGINT PRIMARY KEY AUTO_INCREMENT,
  registered_region_id BIGINT NOT NULL,
  display_name         VARCHAR(50) NOT NULL,              -- 별칭 (예: 어머니)
  phone                VARCHAR(20) NOT NULL,
  registered_lat       DECIMAL(9,6),                     -- 등록 좌표 (쉼터와 같은 정밀도)
  registered_lng       DECIMAL(9,6),
  consent_sms          BOOLEAN NOT NULL DEFAULT FALSE,
  consented_at         DATETIME,
  region_revision      INT NOT NULL DEFAULT 1,            -- 지역 변경 시 +1
  created_at           DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT ck_elder_registered_coordinates CHECK (
    (registered_lat IS NULL AND registered_lng IS NULL)
    OR (registered_lat IS NOT NULL AND registered_lng IS NOT NULL
        AND registered_lat BETWEEN 33 AND 39 AND registered_lng BETWEEN 124 AND 132)
  ),
  FOREIGN KEY (registered_region_id) REFERENCES region(region_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE care_link (                                  -- #02 보호자↔부모님 N:M
  care_link_id       BIGINT PRIMARY KEY AUTO_INCREMENT,
  guardian_id        BIGINT NOT NULL,
  elder_id           BIGINT NOT NULL,
  relationship_label VARCHAR(20),                         -- 자녀/배우자/…
  status_code        ENUM('ACTIVE','RELEASED') NOT NULL DEFAULT 'ACTIVE',
  created_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (guardian_id, elder_id),
  FOREIGN KEY (guardian_id) REFERENCES app_user(user_id),
  FOREIGN KEY (elder_id)    REFERENCES elder_profile(elder_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ===== B. 원천 · 지역 =====
-- (#05 region_source_map — v6.6에서 삭제. 외부 코드는 region.kma_area_code / air_station_id 칸으로 충분)

CREATE TABLE source_record (                              -- #06 수집 원문 · 내용 버전 (격리 포함)
  source_record_id   BIGINT PRIMARY KEY AUTO_INCREMENT,
  batch_id           VARCHAR(40) NOT NULL,                -- 적재 1회 식별 (파일/소켓/HTTP)
  source_name        VARCHAR(40) NOT NULL,
  dataset_code       VARCHAR(40) NOT NULL,                -- 15013199 등
  source_key         VARCHAR(80) NOT NULL,                -- 원천 시설번호 등
  record_hash        CHAR(64) NOT NULL,                   -- 내용 변경 감지
  raw_payload        TEXT NOT NULL,                       -- 원문 한 줄 그대로
  source_observed_at DATETIME,
  fetched_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  validation_status  ENUM('OK','REVIEW','REJECTED') NOT NULL,
  reject_reason_code VARCHAR(10),                         -- E01 칸수, E11 좌표, E20 수용, E21 시간, E30 중복 …
  reject_field       VARCHAR(40),
  UNIQUE (source_name, dataset_code, source_key, record_hash),
  INDEX (batch_id, validation_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ===== C. 쉼터 · 운영조건 =====
CREATE TABLE shelter (                                    -- #07 쉼터
  shelter_id               BIGINT PRIMARY KEY AUTO_INCREMENT,
  current_source_record_id BIGINT NOT NULL,
  region_id                BIGINT NOT NULL,
  shelter_name             VARCHAR(100) NOT NULL,
  address                  VARCHAR(200),
  latitude                 DECIMAL(9,6) NOT NULL,
  longitude                DECIMAL(9,6) NOT NULL,
  capacity                 INT,
  shelter_type             ENUM('HEAT','COLD') NOT NULL,
  eligibility_code         ENUM('OPEN','MEMBER_ONLY','UNKNOWN') NOT NULL DEFAULT 'UNKNOWN',
  hours_status             ENUM('VERIFIED','LLM_PARSED','UNKNOWN') NOT NULL DEFAULT 'UNKNOWN',
  coordinate_status        ENUM('VERIFIED','SUSPECT') NOT NULL DEFAULT 'SUSPECT',  -- 검증 통과 후 VERIFIED
  is_active                BOOLEAN NOT NULL DEFAULT TRUE,
  CHECK (latitude BETWEEN 33 AND 39 AND longitude BETWEEN 124 AND 132),
  CHECK (capacity IS NULL OR capacity >= 1),
  INDEX (region_id, shelter_type, is_active),
  FOREIGN KEY (current_source_record_id) REFERENCES source_record(source_record_id),
  FOREIGN KEY (region_id)                REFERENCES region(region_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE llm_execution (                              -- #16 LLM 실행·검토 기록 (먼저 생성: #08·#09·#14가 참조)
  llm_execution_id BIGINT PRIMARY KEY AUTO_INCREMENT,
  source_record_id BIGINT NULL,
  case_id          BIGINT NULL,                           -- FK는 guidance_case 생성 후 ALTER로 추가
  run_id           BIGINT NULL,
  reviewed_by      BIGINT NULL,
  use_case         ENUM('HEADER_MAP','REMARK_PARSE','MESSAGE_FIRST','MESSAGE_ESCALATION','MESSAGE_LIFTED') NOT NULL,
  model_name       VARCHAR(60) NOT NULL,
  prompt_version   VARCHAR(20) NOT NULL,
  input_masked     TEXT NOT NULL,                         -- 이름·전화·개인 좌표 마스킹 후
  raw_output       TEXT,
  format_check     BOOLEAN,                               -- JSON/스키마 통과
  fact_check       BOOLEAN,                               -- 원문 대조 통과
  fail_reason      ENUM('TIMEOUT','PARSE_ERROR','UNKNOWN_FACT','MISSING_FACT','LIMIT_REACHED') NULL,
  fallback_applied BOOLEAN NOT NULL DEFAULT FALSE,
  latency_ms       INT,
  executed_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  FOREIGN KEY (source_record_id) REFERENCES source_record(source_record_id),
  FOREIGN KEY (reviewed_by)      REFERENCES app_user(user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE shelter_schedule (                           -- #08 쉼터 운영조건 (LLM②)
  schedule_id        BIGINT PRIMARY KEY AUTO_INCREMENT,
  shelter_id         BIGINT NOT NULL,
  source_record_id   BIGINT NOT NULL,
  llm_execution_id   BIGINT NULL,
  day_code           ENUM('WEEKDAY','SAT','SUN','HOLIDAY') NOT NULL,
  condition_code     ENUM('NORMAL','HEAT_WARNING','COLD_WARNING') NOT NULL DEFAULT 'NORMAL',
  opens_at           TIME,
  closes_at          TIME,
  extended_closes_at TIME,                                -- 특보 시 연장
  is_current         BOOLEAN NOT NULL DEFAULT TRUE,
  validation_status  ENUM('OK','REVIEW') NOT NULL DEFAULT 'OK',
  origin             ENUM('RULE','LLM') NOT NULL,
  evidence_text      VARCHAR(300),                        -- 원문 비고 근거
  CHECK (opens_at IS NULL OR closes_at IS NULL OR closes_at > opens_at),
  FOREIGN KEY (shelter_id)       REFERENCES shelter(shelter_id),
  FOREIGN KEY (source_record_id) REFERENCES source_record(source_record_id),
  FOREIGN KEY (llm_execution_id) REFERENCES llm_execution(llm_execution_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE source_header_map (                          -- #09 원천 열 이름 매핑 (LLM①, 소스당 1회)
  header_map_id       BIGINT PRIMARY KEY AUTO_INCREMENT,
  source_name         VARCHAR(40) NOT NULL,
  dataset_code        VARCHAR(40) NOT NULL,               -- 어느 데이터셋 양식인지 (15013199 등)
  raw_header          VARCHAR(80) NOT NULL,               -- "이용가능인원", "수용인원(명)" …
  mapped_field        VARCHAR(40) NOT NULL,               -- capacity, opens_at …
  origin              ENUM('RULE','LLM') NOT NULL,
  llm_execution_id    BIGINT NULL,
  sample_check_passed BOOLEAN NOT NULL DEFAULT FALSE,     -- 표본 20행이 그 타입으로 읽힘
  created_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (source_name, dataset_code, raw_header),
  FOREIGN KEY (llm_execution_id) REFERENCES llm_execution(llm_execution_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ===== D. 위험 · 추천 · 발송 =====
CREATE TABLE risk_event (                                 -- #10 지역별 위험 이벤트 (당일 특보)
  risk_event_id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  region_id                BIGINT NOT NULL,
  current_source_record_id BIGINT NULL,
  event_key                VARCHAR(80) NOT NULL UNIQUE,   -- 중복 수신 차단
  risk_type                ENUM('HEAT','COLD','PM') NOT NULL,
  severity_code            ENUM('ADVISORY','WARNING','BAD','VERY_BAD') NOT NULL,
  revision                 INT NOT NULL DEFAULT 1,        -- 격상·갱신 시 +1
  status_code              ENUM('ACTIVE','LIFTED') NOT NULL DEFAULT 'ACTIVE',
  started_at               DATETIME NOT NULL,
  ended_at                 DATETIME,
  INDEX (region_id, status_code),
  FOREIGN KEY (region_id)                REFERENCES region(region_id),
  FOREIGN KEY (current_source_record_id) REFERENCES source_record(source_record_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE guidance_case (                              -- #11 부모님별 안내 건 (상태 기계)
  case_id         BIGINT PRIMARY KEY AUTO_INCREMENT,
  elder_id        BIGINT NOT NULL,
  risk_event_id   BIGINT NOT NULL,
  region_revision INT NOT NULL,
  risk_revision   INT NOT NULL,
  case_status     ENUM('CREATED','SENT','OPENED','ESCALATED','CLOSED') NOT NULL DEFAULT 'CREATED',
  mode            ENUM('SHELTER','CAUTION') NOT NULL,     -- 폭염·한파 / 미세먼지
  created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  sent_at         DATETIME, opened_at DATETIME, escalated_at DATETIME, closed_at DATETIME,
  close_reason    ENUM('LIFTED','EXPIRED','MANUAL','REGION_CHANGED','CONSENT_REVOKED') NULL,
  web_token_hash  CHAR(64),
  expires_at      DATETIME,
  UNIQUE (elder_id, risk_event_id, region_revision),      -- 같은 특보에 1건(격상은 같은 건 재평가), 지역 변경 시에만 새 건
  INDEX (case_status, sent_at),                           -- 30분 미열람 조회용
  INDEX idx_guidance_web_token_hash (web_token_hash),     -- 문자 링크 토큰으로 안내 건 찾기
  FOREIGN KEY (elder_id)      REFERENCES elder_profile(elder_id),
  FOREIGN KEY (risk_event_id) REFERENCES risk_event(risk_event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE recommendation_run (                         -- #12 조회별 추천 실행
  run_id           BIGINT PRIMARY KEY AUTO_INCREMENT,
  elder_id         BIGINT NOT NULL,
  case_id          BIGINT NULL,
  query_region_id  BIGINT NULL,
  request_source   ENUM('INITIAL','RISK_UPDATE','WEB') NOT NULL,
  location_source  ENUM('REGISTERED','WEB') NOT NULL,
  query_lat        DECIMAL(6,3), query_lng DECIMAL(6,3), accuracy_m INT,   -- 좌표는 소수 3자리(≈100m) 반올림 저장
  CONSTRAINT ck_run_query_coordinates CHECK (
    (query_lat IS NULL AND query_lng IS NULL)
    OR (query_lat IS NOT NULL AND query_lng IS NOT NULL
        AND query_lat BETWEEN 33 AND 39 AND query_lng BETWEEN 124 AND 132)
  ),
  CONSTRAINT ck_run_accuracy CHECK (accuracy_m IS NULL OR accuracy_m >= 0),
  event_revision   INT,
  result_code      ENUM('FOUND','NONE','DATA_UNKNOWN') NOT NULL,
  evaluated_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  FOREIGN KEY (elder_id)        REFERENCES elder_profile(elder_id),
  FOREIGN KEY (case_id)         REFERENCES guidance_case(case_id),
  FOREIGN KEY (query_region_id) REFERENCES region(region_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE candidate_evaluation (                       -- #13 시설별 추천·제외 판정
  evaluation_id     BIGINT PRIMARY KEY AUTO_INCREMENT,
  run_id            BIGINT NOT NULL,
  shelter_id        BIGINT NOT NULL,
  rank_no           TINYINT NULL,                         -- SELECTED만 1~3, 그 외 NULL
  decision_code     ENUM('SELECTED','EXCLUDED','UNVERIFIED') NOT NULL,
  distance_m        INT NOT NULL,
  reason_codes      VARCHAR(100),                         -- CLOSED_AT_WINDOW,MEMBER_ONLY,TOO_FAR,HOURS_UNKNOWN …
  UNIQUE (run_id, shelter_id),
  UNIQUE (run_id, rank_no),                              -- 같은 조회에 같은 순위 둘 금지 (NULL은 여러 건 허용)
  CONSTRAINT ck_candidate_selected_rank CHECK (
    (decision_code = 'SELECTED' AND rank_no IS NOT NULL AND rank_no BETWEEN 1 AND 3)
    OR (decision_code IN ('EXCLUDED','UNVERIFIED') AND rank_no IS NULL)
  ),
  CONSTRAINT ck_candidate_distance CHECK (distance_m >= 0),
  FOREIGN KEY (run_id)           REFERENCES recommendation_run(run_id),
  FOREIGN KEY (shelter_id)       REFERENCES shelter(shelter_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE notification_delivery (                      -- #14 수신자별 발송 작업 (LLM③ 문안 스냅샷)
  notification_id   BIGINT PRIMARY KEY AUTO_INCREMENT,
  case_id           BIGINT NOT NULL,
  elder_id          BIGINT NOT NULL,
  care_link_id      BIGINT NULL,                          -- 자녀 수신이면 지정
  run_id            BIGINT NULL,
  llm_execution_id  BIGINT NULL,
  recipient_type    ENUM('ELDER','GUARDIAN') NOT NULL,            -- 수신자 역할 (채널과 분리)
  channel_code      ENUM('SMS','PUSH','EMAIL','MOCK') NOT NULL,       -- 시연: EMAIL/PUSH 중 1채널 실발송 + 나머지 MOCK
  notification_type ENUM('FIRST','ESCALATION','LIFTED') NOT NULL,
  message_snapshot  TEXT NOT NULL,
  message_origin    ENUM('LLM','RULE') NOT NULL,
  event_revision    INT NOT NULL,
  status_code       ENUM('PENDING','SENDING','SENT','FAILED','UNKNOWN','CANCELLED') NOT NULL DEFAULT 'PENDING',
  idempotency_key   VARCHAR(191) NOT NULL UNIQUE,         -- case+revision+recipient_type+실제 수신자 ID+type
  created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT ck_delivery_recipient CHECK (
    (recipient_type = 'ELDER'    AND care_link_id IS NULL     AND channel_code IN ('SMS','EMAIL','MOCK'))
    OR (recipient_type = 'GUARDIAN' AND care_link_id IS NOT NULL AND channel_code IN ('PUSH','EMAIL','MOCK'))
  ),
  FOREIGN KEY (case_id)          REFERENCES guidance_case(case_id),
  FOREIGN KEY (elder_id)         REFERENCES elder_profile(elder_id),
  FOREIGN KEY (care_link_id)     REFERENCES care_link(care_link_id),
  FOREIGN KEY (run_id)           REFERENCES recommendation_run(run_id),
  FOREIGN KEY (llm_execution_id) REFERENCES llm_execution(llm_execution_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE notification_attempt (                       -- #15 발송 시도 이력 (재시도)
  attempt_id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  notification_id     BIGINT NOT NULL,
  attempt_no          TINYINT NOT NULL,
  provider_message_id VARCHAR(80),
  status_code         ENUM('STARTED','SENT','FAILED','UNKNOWN') NOT NULL DEFAULT 'STARTED',
  error_code          VARCHAR(40),
  started_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  finished_at         DATETIME,
  UNIQUE (notification_id, attempt_no),
  CONSTRAINT ck_attempt_no CHECK (attempt_no >= 1),
  FOREIGN KEY (notification_id) REFERENCES notification_delivery(notification_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- llm_execution ↔ 후행 테이블 참조 (순환 방지로 뒤에서 추가)
ALTER TABLE llm_execution
  ADD FOREIGN KEY (case_id) REFERENCES guidance_case(case_id),
  ADD FOREIGN KEY (run_id)  REFERENCES recommendation_run(run_id);

-- ===== 운영 규칙: Java에서 구현할 사항 (핵심 11개) =====
-- DB 제약(PK/FK/UQ/CHECK)은 SQL이 보장하고, 아래는 코드가 보장한다. 이 SQL만 실행해도 알림이 작동하는 것은 아니다.
--
-- 1. 독립 발송: 부모님 SMS와 활성 보호자별 PUSH를 각각 별도 작업으로 보낸다. 한 수신자의 실패가 다른 발송을 막지 않는다.
--    동의(consent_sms)·활성 연결(care_link ACTIVE)·채널 가능 여부를 수신자마다 검사한다.
-- 2. 발송 상태: PENDING 대기 / SENDING 처리 중 / SENT 공급자 접수 / FAILED 실패 / UNKNOWN 결과 불명 / CANCELLED 미발송 취소.
--    호출 시작을 STARTED 시도로 남기고, FAILED 확인 건만 최대 3회 재시도. UNKNOWN은 확인 전 재발송·미열람 전환 금지.
--    SENT는 "통신사가 받았다"이지 "어르신이 읽었다"가 아니다.
-- 3. 미열람 기준 시각: guidance_case.sent_at = 현재 risk_revision의 부모님 1차 문자 발송 API '접수 완료' 응답 시각.
--    보호자 알림·재시도로 바꾸지 않는다. 문자가 FAILED/UNKNOWN이면 미열람 대상이 아니다.
--    시연 모드(설정값)에서는 부모님 1차 채널이 MOCK이므로 그 모의 발송 완료 시각을 같은 자리에 기록한다. 실운영 모드에서는 MOCK을 기준 시각으로 쓰지 않는다.
-- 4. 30분 미열람 2차: case_status=SENT AND sent_at <= NOW()-30분 AND opened_at IS NULL AND escalated_at IS NULL
--    AND 위험 ACTIVE AND 동의·연결 유효 → 활성 보호자별 ESCALATION 작업 1개씩 + ESCALATED 전환을 한 트랜잭션으로.
--    어르신이 열람하면 미발송 2차 작업은 취소. 발송 직전에도 미열람·동의·연결·위험을 재확인.
-- 5. 위험 버전 변경(격상): 같은 안내 건을 재평가(RISK_UPDATE), risk_revision 갱신, sent_at/opened_at/escalated_at 초기화,
--    CREATED로 되돌려 새 SMS 접수부터 30분 재계산. 이전 버전 대기는 취소, 과거 실행·발송 이력은 보존.
-- 6. 종료: 특보 해제(LIFTED)·만료·수동·동의 철회(CONSENT_REVOKED)·지역 변경(REGION_CHANGED) 시 close_reason과 함께 CLOSED,
--    미발송 대기 취소. 지역 변경은 elder_profile.region_revision +1. 보호자 연결 해제는 그 보호자 몫의 대기만 취소.
--    종료 안내(LIFTED)는 동의·연결이 유효한 수신자에게만. 취소 뒤 추가 재시도 금지.
-- 7. 멱등키: case_id + event_revision + recipient_type + 실제 수신자 ID(ELDER=elder_id, GUARDIAN=guardian_id) + notification_type.
--    재시도도 같은 키. 안내·실행·발송·연결이 같은 부모님·같은 버전을 가리키는지 코드에서 검사(FK는 존재만 보장).
-- 8. 수신자 조합: ELDER = care_link_id NULL + SMS/EMAIL/MOCK, GUARDIAN = care_link_id 필수 + PUSH/EMAIL/MOCK (DB CHECK).
--    최초 등록자는 자동 연결, 추가 보호자는 관리자 확인 후 ACTIVE. 재연결은 기존 RELEASED 행을 ACTIVE로(새 행 X).
-- 9. 좌표: 조회 좌표는 ROUND(값, 3)으로 소수 3자리(≈100m) 저장 — 조회 위치를 대략적으로 기록해 오류 분석에 쓰되 저장 정밀도를 제한한다. 추천 계산은 반올림 전 원본으로.
--    등록·조회 좌표는 둘 다 NULL이거나 국내 범위(33~39/124~132) 한 쌍. 쉼터 좌표 누락·범위 밖 원문은 source_record REJECTED/E11로 격리,
--    shelter 미적재. coordinate_status=SUSPECT인 쉼터는 추천 제외(후보 기록 시 UNVERIFIED, reason COORDINATE_SUSPECT).
-- 10. 추천·운영시간: 후보 평가 0..N건, SELECTED만 1~3위. 당일 시각만 지원(종료>시작, 연장>=종료).
--     자정 넘는·24시간·시각 미상 일정은 원문 보존 + REVIEW, 운영 중 판정에서 제외. 시간표 교체는 기존 행 비활성화 + 새 행 적재를 함께.
-- 11. LLM·시험: LLM은 열 이름 매핑·비고 해석·안내문 3곳만, 같은 작업 자동 재시도 없음, 실패 시 수동 확인/미상/템플릿 대체 + llm_execution 기록.
--     EMAIL/MOCK은 시험용(실발송과 분리, 시험 주소는 설정값). 시연 채널은 기획안 F10 기준. DB와 Java는 같은 시간 기준.
--
-- 구현 참고(여기서 고정하지 않음): 동시 실행 제어 방식, UNKNOWN 결과 확인 방법(공급자 조회/수동), MySQL 버전·CHECK 적용 확인.
