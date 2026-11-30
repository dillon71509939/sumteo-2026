# 숨터 API (v3) — 12주차 코드 기준으로 다시 짠 버전

폭염·한파·미세먼지 특보가 나면 **부모님께 문자(쉼터 안내 + 지도 링크)**, **자녀에게 알림**을 보내고,
부모님이 30분 동안 열지 않으면 자녀에게 한 번 더 알리는 서버 + 화면 3개.

수업의 스터디룸 예약 API 와 **같은 폴더 구조 · 이름 규칙 · 응답 · 오류 처리 · JWT 보안**으로 만들었습니다.
(Spring Boot 3.5 · Java 21 · JPA · Spring Security · Swagger. DB 만 MySQL — 제출한 DDL v6.7 이 MySQL 문법이라서)

문서는 `docs/` 에 번호 순서대로 읽으면 됩니다.
- `00_먼저_읽기` — 212개 파일을 세 덩어리로 나눠 보는 법, 읽는 순서 (여기부터)
- `01_교수님_폴더_구조` — 교수님 폴더 10개, 교수님 파일이 숨터에서 어떻게 됐나
- `02_무엇이_바뀌었나` — 이전 코드(v2)와 차이
- `03_한_기능_따라가기` — "부모님 등록" 한 건을 코드로 끝까지
- `04_전체_해설판` — 모든 파일 · 핵심 메서드 (사전처럼)
- `05_흐름_설명서` — 특보 → 안내 → 발송 흐름, 예상 질문
- `06_교수님_코드_설명` — 교수님 코드 28개(응답 · 오류 · JWT · 보안 설정)를 코드와 함께 설명
- `07_배포_가이드` — 팀 서버에 올리는 순서 (jar · Docker · 포트)
- `08_협업_규칙과_역할` — 깃 사용 규칙, 팀원별 담당과 할 일

## 1. DB 준비 (MySQL 8 + DBeaver)

MySQL 에 root 로 접속한 연결의 SQL 편집기에서 **순서대로** 붙여 넣고 **Alt+X**.

| 순서 | 파일 | 하는 일 |
|---|---|---|
| ① | `database/00_create_db.sql` | `sumteo` DB 만들기 (한 번만) |
| ② | `database/01_schema.sql` | 표 15개 — 제출한 DDL v6.7 그대로. 다시 실행하면 지우고 새로 만든다 |
| ③ | `database/02_seed.sql` | 인천 12지역 · 계정 2개 · 부모님 1명 · 남동구 쉼터 8곳 |

확인: `SELECT login_id, role_code FROM app_user;` → 2줄

기본 계정: `admin` / `admin1234` (ADMIN) · `daughter` / `guardian1234` (GUARDIAN)

> v2 를 쓰던 PC: 예전 `sumteo` DB 가 있어도 ② → ③ 만 다시 실행하면 됩니다 (비밀번호 저장 방식이 BCrypt 로 바뀌어서 꼭 다시 넣어야 로그인됩니다).

## 2. 실행 (IntelliJ)

1. 이 폴더를 **한글·공백이 없는 경로**에 둡니다 (예: `C:\sumteo-api`).
2. **File → Open → 이 폴더**(build.gradle.kts 가 있는 곳) → Gradle 로딩 기다리기 (처음엔 몇 분)
3. 설정 파일 만들기: `.env.example` 을 복사해 이름을 **`.env`** 로 바꾸고 값을 채웁니다 (제출용 zip 에는 `.env` 가 이미 들어 있습니다).

   ```
   DB_PASSWORD=내MySQL비밀번호
   ```
   MySQL 포트가 3307 인 PC 는 `DB_URL` 줄의 `3306` 을 `3307` 로 바꿉니다.
   `.env` 는 깃허브에 올라가지 않습니다(`.gitignore`). `application.yml` 은 고치지 않습니다.
4. `src/main/java/kr/ac/kopo/sumteo/SumteoApiApplication` ▶
5. Run 창에 `Started SumteoApiApplication` 이 나오면 성공

| 접속 | 주소 |
|---|---|
| API 문서 (Swagger) | http://localhost:8080/swagger-ui.html |
| 보호자 웹앱 | http://localhost:8080/ |
| 관리자 콘솔 | http://localhost:8080/admin/ |
| 부모님 페이지 | Run 창의 `[MOCK 발송]` 문자에 찍힌 `/w/…` 링크 |

| 안 될 때 | 원인 → 할 일 |
|---|---|
| `Access denied for user 'root'` | `.env` 의 DB_PASSWORD 가 없거나 틀림 → 3번 |
| `Unknown database 'sumteo'` | ① 을 안 돌림 |
| `Schema-validation: missing table` | ② 를 안 돌림 |
| `Communications link failure` | MySQL 이 꺼져 있거나 포트가 다름 (3306/3307) |
| `Port 8080 was already in use` | 수업 서버 등 다른 서버를 끄거나 `SERVER_PORT=8081` |
| getter 가 없다는 빨간 줄 | Settings → Annotation Processors → Enable annotation processing (Lombok) |
| 로그인이 안 됨 | ③ 을 다시 실행 (v2 시드의 비밀번호는 못 읽음) |

## 3. 점검

서버를 켠 채로 프로젝트 폴더에서:

```powershell
java checker\SumteoCheck.java        # 1~5단계 전부 (약 139개)
java checker\SumteoCheck.java 4      # 4단계(특보 → 안내 → 발송 → 열람 → 격상 → 해제)만
```

## 4. 시연 순서

시연할 때 `.env` 에 넣으면 좋은 값 (바꾼 뒤 서버를 다시 켭니다):

| `.env` | 뜻 |
|---|---|
| `SUMTEO_DEMO_RECOMMEND_TIME=14:00` | 밤에 시연해도 쉼터가 "열림"으로 판정되게 (시연 모드 전용) |
| `SUMTEO_GUIDANCE_ESCALATE_MINUTES=1` | 미열람 2차 알림을 30분 → 1분으로 |

한 브라우저에서 **관리자 콘솔 창과 보호자 웹앱 창을 같이 열어 둘 수 있습니다** (로그인이 창마다 따로입니다. 창을 닫으면 로그아웃됩니다).
보호자 화면과 관리자 "특보·안내" 탭은 15초마다 스스로 새로 고칩니다.

1. 관리자 콘솔 → **특보·안내** → `남동구 · 폭염 · 주의보` → **발효 / 격상**
2. Run 창에 부모님 문자와 `/w/…` 링크가 찍힌다. 안내 줄을 누르면 추천 후보(추천 3곳 + 빠진 곳과 이유) · 보낸 문장 · 발송 결과
3. 링크를 열면 **열람 기록** + 쉼터 목록·지도. "지금 내 위치로 다시 찾기"
4. 열지 않고 기다리면 자녀에게 **2차 알림**
5. `경보` 로 다시 누르면 **격상 재계산**(버전 v2 로 새 문자), 한 번 더 누르면 "다시 보내지 않았습니다", **해제** 를 누르면 종료 안내
6. **데이터 수집** 탭에서 CSV 를 올리면 정상/확인필요/격리 건수와 사유 코드 (공공데이터의 EUC-KR 파일도 그대로 올리면 됩니다)
7. 보호자 웹앱(`daughter`)에서 부모님 상세 · 안내 내역, 관리자 **대시보드**에서 열람률·발송 성공률
8. 보호자 웹앱 → **+ 부모님 등록**: 집 위치는 지도를 눌러 고릅니다

## 5. 폴더 구조

```
kr.ac.kopo.sumteo
├─ config       SecurityConfig · JpaConfig · SwaggerConfig · JacksonConfig · SchedulerConfig · WebConfig
├─ constant     ResponseStatus · Role · CaseStatus · RiskType · DeliveryStatus … (enum 30개)
├─ controller   Auth · User · Elder · CareLink · Region · Source · Shelter · RiskEvent · GuidanceCase
│               Recommendation · Message · Notification · Web · Admin · Health  (+ Controller)
├─ domain       BaseCreatedEntity + 엔티티 15개 (DDL v6.7 의 표 15개와 1:1)
├─ dto          ResponseDto + 기능별 폴더 14개 (요청·응답 DTO)
├─ error        ErrorCode · ErrorResponseDto · GlobalExceptionHandler · exception/ (13개)
├─ jwt          JwtUtil · JwtFilter 등 9개 (수업 코드) + WebLinkTokenUtil
├─ repository   엔티티마다 1개 (JpaRepository · @Query)
├─ service      업무 규칙 20개 — 중심은 GuidanceFlowService(순서) · GuidanceCaseService(안내 1건)
├─ util         ResponseUtil · GeoUtil · ParseUtil · TextUtil · HashUtil
├─ client       LlmClient · PublicDataClient · MessageSender · FcmClient      (바깥 호출)
└─ scheduler    GuidanceScheduler(1분마다) · SocketReceiver(9090 포트)         (스스로 도는 일)

src/main/resources/application.yml · static/ (화면 3개)
database/  00_create_db · 01_schema(DDL v6.7) · 02_seed · 03_queries(핵심 쿼리 8개)
checker/   SumteoCheck.java (점검 프로그램)
docs/      00_먼저_읽기 ~ 08_협업_규칙과_역할 (번호 순서대로)
```

## 6. API 명세서 ↔ 코드

| No | API | Controller → Service |
|---|---|---|
| 1~3 | /auth/login · refresh · logout | `AuthController` → `AuthService` |
| 4~6 | /users · /users/me · /users/me/push-token | `UserController` → `UserService` |
| 7~10 | /elders … /consent | `ElderController` → `ElderService` |
| 11~13 | /care-links | `CareLinkController` → `CareLinkService` |
| 14 | /regions | `RegionController` → `RegionService` |
| 15~19 | 공공 API 5종 | `client/PublicDataClient` (+ `POST /sources/fetch`) |
| 20~22 | /sources/import · records · header-map | `SourceController` → `SourceImportService` · `SourceRecordService` |
| 23~25 | /shelters … /schedule/parse | `ShelterController` → `ShelterService` |
| 26~27 | /risk-events | `RiskEventController` → `GuidanceFlowService` · `RiskEventService` |
| 28~30 | /guidance-cases | `GuidanceCaseController` → `GuidanceFlowService` · `GuidanceCaseService` |
| 31~32 | /recommendations | `RecommendationController` → `RecommendationService` |
| 33 | /messages/compose | `MessageController` → `MessageService` |
| 34~36 | /notifications | `NotificationController` → `GuidanceFlowService` · `NotificationService` |
| 37 | scheduler 1분 | `scheduler/GuidanceScheduler` |
| 38~39 | FCM · SMS 모의 · SMTP | `client/FcmClient` · `MessageSender` |
| 40~42 | /w/{token} | `WebController` → `WebGuidanceService` |
| 43 | 웹 지도 | `static/w/index.html` |
| 44~47 | /admin/* | `AdminController` → `AdminService` · `CareLinkService` |

## 7. 아직 설정이 필요한 것 (코드는 있음)

`application.yml` 의 `sumteo:` 아래. 값은 `.env` 에 넣습니다.

- **LLM**: `LLM_BASE_URL` · `LLM_API_KEY` (OpenAI 호환). 비우면 ① 열 이름은 사전만, ② 비고는 규칙만, ③ 안내문은 기본 문장.
- **공공데이터포털 키**: `DATA_GO_KR_KEY` (Encoding · Decoding 어느 쪽이든). 비우면 CSV 올리기·관리자 발효로만. 조회 → 발효 → 해제의 길은 응답을 흉내 낸 가짜 서버로 확인했고, **실제 응답으로는 검증하지 못했습니다.**
- **FCM**: `sumteo.sender.fcm-service-account-file`. 보호자 앱이 아직 웹앱이라 시연은 MOCK 또는 EMAIL.
- **region 표**: 제물포구·영종구·검단구 행정코드, 특보구역 코드, 측정소 이름은 시드에 임시값.

## 8. 수업 예제와 다르게 둔 곳

| | 수업 예제 | 숨터 | 이유 |
|---|---|---|---|
| DB | PostgreSQL | MySQL | 제출한 DDL v6.7 을 바꾸지 않으려고 |
| 목록 주소 | `POST /xxx/list?page&limit` | `GET /xxx` | 제출한 API 명세서의 주소 그대로 |
| 엔티티 부모 | `BaseEntity`(created_by 등 4칸) | `BaseCreatedEntity`(created_at) | DDL 에 그 칸들이 없어서 |
| 폴더 | 10개 | + `client` · `scheduler` | 바깥 호출 · 스스로 도는 일의 자리 |
