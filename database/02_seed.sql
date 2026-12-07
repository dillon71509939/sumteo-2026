-- ③ 기본 데이터 (시연용). 01_schema.sql 다음에 실행합니다.
-- 포함: 인천 기준 지역 12행(시 1 + 군·구 11) · 계정 2개 · 부모님 1명 + 연결 · 남동구 샘플 쉼터 8곳(무더위 6 · 한파 2, 원문·운영시간 포함)
USE sumteo;
SET NAMES utf8mb4;   -- 한글이 깨지지 않게 (Docker 로 자동 실행될 때도)

-- ===== #04 region: 인천광역시 1행 + 군·구 11행 (2026년 7월 개편 기준 2군 9구) =====
-- region_code: 시군구 코드 (2026년 7월 개편 뒤 기준. 제물포구 28125 · 영종구 28155 · 서해구 28275 · 검단구 28290 — 이슈 #4, 국가법령정보센터 시군구 코드표).
-- kma_area_code: 기상청 특보구역. 특보 폴링은 코드 또는 region_name 이 특보 문장에 포함되면 매칭한다 → 코드는 특보구역 표로 확인 후 채운다.
-- air_station_id: 에어코리아 측정소명(군·구 대표 1곳). 측정소 목록(15073861 getMsrstnList)으로 확인 후 교체 가능.
INSERT INTO region (region_id, parent_region_id, region_code, region_name, kma_area_code, air_station_id) VALUES
 (1, NULL, '28',       '인천광역시', 'L1090000', NULL),
 (2, 1,    '28177',    '미추홀구',   NULL, '숭의'),
 (3, 1,    '28185',    '연수구',     NULL, '송도'),
 (4, 1,    '28200',    '남동구',     NULL, '구월동'),
 (5, 1,    '28237',    '부평구',     NULL, '부평'),
 (6, 1,    '28245',    '계양구',     NULL, '계산'),
 (7, 1,    '28275',    '서해구',     NULL, '연희'),
 (8, 1,    '28125',    '제물포구',   NULL, '송림'),
 (9, 1,    '28155',    '영종구',     NULL, '운서'),
 (10, 1,   '28290',    '검단구',     NULL, '검단'),
 (11, 1,   '28710',    '강화군',     'L1090200', '강화'),
 (12, 1,   '28720',    '옹진군',     'L1090300', '영흥');

-- ===== #01 app_user: 관리자 / 보호자 (비밀번호: admin1234 / guardian1234 — BCrypt 로 암호화해 둔 값) =====
INSERT INTO app_user (user_id, login_id, password_hash, display_name, phone, role_code) VALUES
 (1, 'admin',  '$2a$10$FHR1JZY5iuEq58Sfpfel5uq37KrOnsCAN5NVbx/yQJY0XoMUu45YS', '관리자', NULL, 'ADMIN'),
 (2, 'daughter', '$2a$10$U4oyo5kh/lak6JDgZP2ageXl2J69jwhJWCr5eRihyo1u4pKQZWTVG', '딸 A', '010-1111-2222', 'GUARDIAN');

-- ===== #03 elder_profile + #02 care_link: 남동구 구월동 어머니 (등록 좌표 = 남동구청 부근) =====
INSERT INTO elder_profile (elder_id, registered_region_id, display_name, phone, registered_lat, registered_lng, consent_sms, consented_at) VALUES
 (1, 4, '어머니', '010-9999-0000', 37.447600, 126.731400, TRUE, NOW());
INSERT INTO care_link (care_link_id, guardian_id, elder_id, relationship_label, status_code) VALUES (1, 2, 1, '자녀', 'ACTIVE');

-- ===== #06 source_record: 쉼터 원문 6줄 (CSV 한 줄을 JSON 으로 보관) =====
INSERT INTO source_record (source_record_id, batch_id, source_name, dataset_code, source_key, record_hash, raw_payload, validation_status) VALUES
 (1, 'SEED', 'DATA_GO_KR', '15013199', 'S-0001', SHA2('S-0001|v1', 256), '{"시설번호":"S-0001","시설명":"남동구청 민원실","소재지도로명주소":"인천광역시 남동구 소래로 633","위도":"37.4478","경도":"126.7318","이용가능인원":"80","시설구분":"관공서","평일운영시작시각":"09:00","평일운영종료시각":"18:00","비고":"폭염특보시 21시까지 연장"}', 'OK'),
 (2, 'SEED', 'DATA_GO_KR', '15013199', 'S-0002', SHA2('S-0002|v1', 256), '{"시설번호":"S-0002","시설명":"구월3동 행정복지센터","소재지도로명주소":"인천광역시 남동구 구월로 310","위도":"37.4462","경도":"126.7301","이용가능인원":"50","시설구분":"관공서","평일운영시작시각":"09:00","평일운영종료시각":"18:00","토요일운영시작시각":"","토요일운영종료시각":"","비고":""}', 'OK'),
 (3, 'SEED', 'DATA_GO_KR', '15013199', 'S-0003', SHA2('S-0003|v1', 256), '{"시설번호":"S-0003","시설명":"구월동 늘푸른 경로당","소재지도로명주소":"인천광역시 남동구 구월남로 120","위도":"37.4484","경도":"126.7325","이용가능인원":"30","시설구분":"경로당","평일운영시작시각":"10:00","평일운영종료시각":"17:00","비고":"회원 이용"}', 'OK'),
 (4, 'SEED', 'DATA_GO_KR', '15013199', 'S-0004', SHA2('S-0004|v1', 256), '{"시설번호":"S-0004","시설명":"남동구 중앙도서관","소재지도로명주소":"인천광역시 남동구 구월로 320","위도":"37.4455","경도":"126.7340","이용가능인원":"200","시설구분":"도서관","평일운영시작시각":"09:00","평일운영종료시각":"22:00","토요일운영시작시각":"09:00","토요일운영종료시각":"18:00","일요일운영시작시각":"09:00","일요일운영종료시각":"18:00","비고":""}', 'OK'),
 (5, 'SEED', 'DATA_GO_KR', '15013199', 'S-0005', SHA2('S-0005|v1', 256), '{"시설번호":"S-0005","시설명":"구월 새마을금고 본점","소재지도로명주소":"인천광역시 남동구 인하로 500","위도":"37.4500","경도":"126.7270","이용가능인원":"20","시설구분":"금융기관","평일운영시작시각":"09:00","평일운영종료시각":"16:00","비고":""}', 'OK'),
 (6, 'SEED', 'DATA_GO_KR', '15013199', 'S-0006', SHA2('S-0006|v1', 256), '{"시설번호":"S-0006","시설명":"간석동 노인복지관","소재지도로명주소":"인천광역시 남동구 석정로 400","위도":"37.4495","경도":"126.7330","이용가능인원":"120","시설구분":"복지관","평일운영시작시각":"","평일운영종료시각":"","비고":"운영시간 별도 문의"}', 'REVIEW');
UPDATE source_record SET reject_reason_code='E21', reject_field='hours' WHERE source_record_id=6;

-- ===== #07 shelter (원문 1:1) =====
INSERT INTO shelter (shelter_id, current_source_record_id, region_id, shelter_name, address, latitude, longitude, capacity, shelter_type, eligibility_code, hours_status, coordinate_status, is_active) VALUES
 (1, 1, 4, '남동구청 민원실',        '인천광역시 남동구 소래로 633',   37.447800, 126.731800, 80,  'HEAT', 'OPEN',        'VERIFIED', 'VERIFIED', TRUE),
 (2, 2, 4, '구월3동 행정복지센터',   '인천광역시 남동구 구월로 310',   37.446200, 126.730100, 50,  'HEAT', 'OPEN',        'VERIFIED', 'VERIFIED', TRUE),
 (3, 3, 4, '구월동 늘푸른 경로당',   '인천광역시 남동구 구월남로 120', 37.448400, 126.732500, 30,  'HEAT', 'MEMBER_ONLY', 'VERIFIED', 'VERIFIED', TRUE),
 (4, 4, 4, '남동구 중앙도서관',      '인천광역시 남동구 구월로 320',   37.445500, 126.734000, 200, 'HEAT', 'OPEN',        'VERIFIED', 'VERIFIED', TRUE),
 (5, 5, 4, '구월 새마을금고 본점',   '인천광역시 남동구 인하로 500',   37.450000, 126.727000, 20,  'HEAT', 'OPEN',        'VERIFIED', 'VERIFIED', TRUE),
 (6, 6, 4, '간석동 노인복지관',      '인천광역시 남동구 석정로 400',   37.449500, 126.733000, 120, 'HEAT', 'OPEN',        'UNKNOWN',  'VERIFIED', TRUE);

-- ===== #08 shelter_schedule: 요일별 시간표 (RULE) + 특보 시 연장 1건 (비고 "폭염특보시 21시까지 연장"을 규칙으로 읽은 결과) =====
INSERT INTO shelter_schedule (shelter_id, source_record_id, day_code, condition_code, opens_at, closes_at, is_current, validation_status, origin, evidence_text) VALUES
 (1, 1, 'WEEKDAY', 'NORMAL', '09:00', '18:00', TRUE, 'OK', 'RULE', '09:00~18:00'),
 (2, 2, 'WEEKDAY', 'NORMAL', '09:00', '18:00', TRUE, 'OK', 'RULE', '09:00~18:00'),
 (3, 3, 'WEEKDAY', 'NORMAL', '10:00', '17:00', TRUE, 'OK', 'RULE', '10:00~17:00'),
 (4, 4, 'WEEKDAY', 'NORMAL', '09:00', '22:00', TRUE, 'OK', 'RULE', '09:00~22:00'),
 (4, 4, 'SAT',     'NORMAL', '09:00', '18:00', TRUE, 'OK', 'RULE', '09:00~18:00'),
 (4, 4, 'SUN',     'NORMAL', '09:00', '18:00', TRUE, 'OK', 'RULE', '09:00~18:00'),
 (5, 5, 'WEEKDAY', 'NORMAL', '09:00', '16:00', TRUE, 'OK', 'RULE', '09:00~16:00'),
 (6, 6, 'WEEKDAY', 'NORMAL', NULL,    NULL,    TRUE, 'REVIEW', 'RULE', '운영시간 별도 문의');

INSERT INTO shelter_schedule (shelter_id, source_record_id, day_code, condition_code, opens_at, closes_at, extended_closes_at, is_current, validation_status, origin, evidence_text) VALUES
 (1, 1, 'WEEKDAY', 'HEAT_WARNING', NULL, NULL, '21:00', TRUE, 'OK', 'RULE', '폭염특보시 21시까지 연장'),
 (1, 1, 'SAT', 'HEAT_WARNING', NULL, NULL, '21:00', TRUE, 'OK', 'RULE', '폭염특보시 21시까지 연장'),
 (1, 1, 'SUN', 'HEAT_WARNING', NULL, NULL, '21:00', TRUE, 'OK', 'RULE', '폭염특보시 21시까지 연장'),
 (1, 1, 'HOLIDAY', 'HEAT_WARNING', NULL, NULL, '21:00', TRUE, 'OK', 'RULE', '폭염특보시 21시까지 연장');   -- 연장 시각은 요일마다 한 줄 (요일을 말하지 않은 비고는 모든 요일에 같은 시각)

-- ===== 한파쉼터 2곳 (COLD). 같은 건물이어도 한파쉼터 데이터셋(15139703)에서 온 별도 원문·별도 쉼터 행 =====
INSERT INTO source_record (source_record_id, batch_id, source_name, dataset_code, source_key, record_hash, raw_payload, validation_status) VALUES
 (7, 'SEED', 'MOIS', '15139703', 'C-0001', SHA2('C-0001|v1', 256), '{"시설번호":"C-0001","시설명":"구월3동 행정복지센터","소재지도로명주소":"인천광역시 남동구 구월로 310","위도":"37.4462","경도":"126.7301","이용가능인원":"40","시설구분":"관공서","평일운영시작시각":"09:00","평일운영종료시각":"18:00","비고":"한파특보시 20시까지 연장"}', 'OK'),
 (8, 'SEED', 'MOIS', '15139703', 'C-0002', SHA2('C-0002|v1', 256), '{"시설번호":"C-0002","시설명":"남동구 중앙도서관","소재지도로명주소":"인천광역시 남동구 구월로 320","위도":"37.4455","경도":"126.7340","이용가능인원":"150","시설구분":"도서관","평일운영시작시각":"09:00","평일운영종료시각":"22:00","토요일운영시작시각":"09:00","토요일운영종료시각":"18:00","일요일운영시작시각":"09:00","일요일운영종료시각":"18:00","비고":""}', 'OK');
INSERT INTO shelter (shelter_id, current_source_record_id, region_id, shelter_name, address, latitude, longitude, capacity, shelter_type, eligibility_code, hours_status, coordinate_status, is_active) VALUES
 (7, 7, 4, '구월3동 행정복지센터', '인천광역시 남동구 구월로 310', 37.446200, 126.730100, 40,  'COLD', 'OPEN', 'VERIFIED', 'VERIFIED', TRUE),
 (8, 8, 4, '남동구 중앙도서관',    '인천광역시 남동구 구월로 320', 37.445500, 126.734000, 150, 'COLD', 'OPEN', 'VERIFIED', 'VERIFIED', TRUE);
INSERT INTO shelter_schedule (shelter_id, source_record_id, day_code, condition_code, opens_at, closes_at, extended_closes_at, is_current, validation_status, origin, evidence_text) VALUES
 (7, 7, 'WEEKDAY', 'NORMAL',       '09:00', '18:00', NULL,    TRUE, 'OK', 'RULE', '09:00~18:00'),
 (7, 7, 'WEEKDAY', 'COLD_WARNING', NULL,    NULL,    '20:00', TRUE, 'OK', 'RULE', '한파특보시 20시까지 연장'),
 (7, 7, 'SAT', 'COLD_WARNING', NULL,    NULL,    '20:00', TRUE, 'OK', 'RULE', '한파특보시 20시까지 연장'),
 (7, 7, 'SUN', 'COLD_WARNING', NULL,    NULL,    '20:00', TRUE, 'OK', 'RULE', '한파특보시 20시까지 연장'),
 (7, 7, 'HOLIDAY', 'COLD_WARNING', NULL,    NULL,    '20:00', TRUE, 'OK', 'RULE', '한파특보시 20시까지 연장'),
 (8, 8, 'WEEKDAY', 'NORMAL',       '09:00', '22:00', NULL,    TRUE, 'OK', 'RULE', '09:00~22:00'),
 (8, 8, 'SAT',     'NORMAL',       '09:00', '18:00', NULL,    TRUE, 'OK', 'RULE', '09:00~18:00'),
 (8, 8, 'SUN',     'NORMAL',       '09:00', '18:00', NULL,    TRUE, 'OK', 'RULE', '09:00~18:00');

-- ===== #09 source_header_map: 이 데이터셋의 열 이름 사전 (RULE) =====
INSERT INTO source_header_map (source_name, dataset_code, raw_header, mapped_field, origin, sample_check_passed) VALUES
 ('DATA_GO_KR','15013199','시설번호','source_key','RULE',TRUE),
 ('DATA_GO_KR','15013199','시설명','shelter_name','RULE',TRUE),
 ('DATA_GO_KR','15013199','소재지도로명주소','address','RULE',TRUE),
 ('DATA_GO_KR','15013199','위도','latitude','RULE',TRUE),
 ('DATA_GO_KR','15013199','경도','longitude','RULE',TRUE),
 ('DATA_GO_KR','15013199','이용가능인원','capacity','RULE',TRUE),
 ('DATA_GO_KR','15013199','시설구분','facility_type','RULE',TRUE),
 ('DATA_GO_KR','15013199','평일운영시작시각','weekday_open','RULE',TRUE),
 ('DATA_GO_KR','15013199','평일운영종료시각','weekday_close','RULE',TRUE),
 ('DATA_GO_KR','15013199','토요일운영시작시각','sat_open','RULE',TRUE),
 ('DATA_GO_KR','15013199','토요일운영종료시각','sat_close','RULE',TRUE),
 ('DATA_GO_KR','15013199','일요일운영시작시각','sun_open','RULE',TRUE),
 ('DATA_GO_KR','15013199','일요일운영종료시각','sun_close','RULE',TRUE),
 ('DATA_GO_KR','15013199','비고','remark','RULE',TRUE);

-- 시연 순서: 관리자 콘솔 → 특보·안내 탭 → 남동구(region_id=4) · HEAT · WARNING · ISSUED 발효
--   → 어머니(elder 1) 안내 건 생성 → 추천(민원실·행정복지센터·도서관 선택, 경로당 회원제 제외, 금고 반경 밖/시간, 복지관 시간 미상)
--   → MOCK 문자 콘솔 출력 + 보호자 알림 → 콘솔의 /w/{token} 링크 열람 → 30분 미열람 시 2차 알림
