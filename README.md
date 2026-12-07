# 숨터 API (v3) — 12주차 코드 기준으로 다시 짠 버전

폭염·한파·미세먼지 특보가 나면 **부모님께 문자(쉼터 안내 + 지도 링크)**, **자녀에게 알림**을 보내고,
부모님이 30분 동안 열지 않으면 자녀에게 한 번 더 알리는 서버 + 화면 3개.

수업의 스터디룸 예약 API 와 **같은 폴더 구조 · 이름 규칙 · 응답 · 오류 처리 · JWT 보안**으로 만들었습니다.
(Spring Boot 3.5 · Java 21 · JPA · Spring Security · Swagger. DB 만 MySQL — 제출한 DDL v6.7 이 MySQL 문법이라서)

문서는 `docs/` 에 번호 순서대로 읽으면 됩니다.
- `00_먼저_읽기` — 파일을 세 덩어리로 나눠 보는 법, 읽는 순서 (여기부터)
- `01_교수님_폴더_구조` — 교수님 폴더 10개, 교수님 파일이 숨터에서 어떻게 됐나
- `02_무엇이_바뀌었나` — 이전 코드(v2)와 차이
- `03_한_기능_따라가기` — "부모님 등록" 한 건을 코드로 끝까지
- `04_전체_해설판` — 모든 파일 · 핵심 메서드 (사전처럼)
- `05_흐름_설명서` — 특보 → 안내 → 발송 흐름, 예상 질문
- `06_교수님_코드_설명` — 교수님 코드 28개(응답 · 오류 · JWT · 보안 설정)를 코드와 함께 설명
- `07_배포_가이드` — 팀 서버에 올리는 순서 (jar · Docker · 포트)
- `08_협업_규칙과_역할` — 깃 사용 규칙, 팀원별 담당과 할 일

`docs/` 는 11월 말에 코드를 익히려고 쓴 문서입니다. **12/3 제출 뒤에 바뀐 내용은 이 README 의 9번이 기준**입니다.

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
java checker\SumteoCheck.java        # 1~5단계 전부 (183개)
java checker\SumteoCheck.java 4      # 4단계(특보 → 안내 → 발송 → 열람 → 격상 → 해제)만
```

깃허브에 올릴 때마다 같은 점검이 자동으로 돕니다. 빈 MySQL 에 서버를 실제로 띄워 183개를 확인하고, 하나라도 실패하면 배포하지 않습니다.

## 4. 시연 순서

시연할 때 `.env` 에 넣으면 좋은 값 (바꾼 뒤 서버를 다시 켭니다):

| `.env` | 뜻 |
|---|---|
| `SUMTEO_DEMO_RECOMMEND_TIME=14:00` | 밤에 시연해도 쉼터가 "열림"으로 판정되게 (시연 모드 전용) |
| `SUMTEO_GUIDANCE_ESCALATE_MINUTES=1` | 미열람 2차 알림을 30분 → 1분으로 |

화면은 3개입니다.

| 화면 | 주소 | 누가 | 하는 일 |
|---|---|---|---|
| 관리자 콘솔 | `/admin/` (`admin` / `admin1234`) | 시연자 | 왼쪽 메뉴: 운영 현황 · 특보·안내 · 발송 관리 · 사용자 관리 · 쉼터 · 데이터 수집 · LLM 기록 |
| 보호자 화면 | `/app/` (`daughter` / `guardian1234`) | 자녀 | 부모님 등록(주소로 찾기 · 지도에서 고르기), 댁 근처 쉼터, 안내 내역 |
| 부모님 화면 | 문자 속 `/w/…` 링크 | 부모님 | 가까운 쉼터 목록 · 지도 · 길찾기 (로그인 없음) |

로그인 화면은 `/app/` 하나입니다. 관리자 계정으로 로그인하면 `/admin/` 으로, 보호자 계정이면 `/app/` 에 남습니다. 위 비밀번호는 `02_seed.sql` 을 넣은 PC 의 값이고, 배포 서버의 계정은 최종 서비스 설명서에 적었습니다.

**시연은 관리자 콘솔의 "특보·안내" 메뉴에서 합니다.**

1. 지역 **남동구** · 종류 **폭염** · 단계 **주의보** → **발효 / 격상** → 아래 "안내 건"에 부모님 줄이 생긴다 (상태: 문자 보냄)
2. 그 줄을 누르면 상세 창: 추천한 쉼터 3곳과 빠진 곳의 이유, 부모님이 받은 문자, 자녀가 받은 알림. 문자 속 `/w/…` 링크를 새 창에 열면 부모님 화면
3. 부모님 화면을 연 뒤 15초 안에 관리자 화면의 상태가 "열람"으로 바뀐다
4. 단계를 **경보**로 바꿔 **발효 / 격상** → 같은 안내가 새 문자로 다시 나간다. 한 번 더 누르면 중복이라 다시 보내지 않는다
5. 아래 특보 목록에서 그 줄의 **특보 해제** → 종료 안내가 나가고 상태가 "종료 · 특보 해제"
6. (3번에서 열지 않고 기다리면) 자녀에게 **2차 알림** — `.env` 에 `SUMTEO_GUIDANCE_ESCALATE_MINUTES=1` 이면 1분 뒤

질문이 나오면 보여 줄 것: **운영 현황**(열람률·발송 성공률·처리할 일), **데이터 수집**(CSV → 정상/확인필요/격리와 사유, 공공 API 로 받기), **발송 관리**(실패·재시도), **사용자 관리**(가입한 보호자와 연결된 부모님), **LLM 기록**.

한 브라우저에서 관리자 창과 보호자 창을 같이 열어 둘 수 있습니다(로그인이 창마다 따로, 창을 닫으면 로그아웃).

## 5. 폴더 구조

```
kr.ac.kopo.sumteo
├─ config       SecurityConfig · JpaConfig · SwaggerConfig · JacksonConfig · SchedulerConfig · WebConfig
├─ constant     ResponseStatus · Role · CaseStatus · RiskType · DeliveryStatus … (31개)
├─ controller   Auth · User · Elder · CareLink · Region · Source · Shelter · RiskEvent · GuidanceCase
│               Recommendation · Message · Notification · Web · Admin · Health  (+ Controller)
├─ domain       BaseCreatedEntity + 엔티티 15개 (DDL v6.7 의 표 15개와 1:1)
├─ dto          ResponseDto + 기능별 폴더 14개 (요청·응답 DTO)
├─ error        ErrorCode · ErrorResponseDto · GlobalExceptionHandler · exception/ (13개)
├─ jwt          JwtUtil · JwtFilter 등 9개 (수업 코드) + WebLinkTokenUtil
├─ repository   엔티티마다 1개 (JpaRepository · @Query)
├─ service      업무 규칙 22개 — 중심은 GuidanceFlowService(순서) · GuidanceCaseService(안내 1건)
├─ util         ResponseUtil · GeoUtil · ParseUtil · TextUtil · HashUtil
├─ client       LlmClient · PublicDataClient · KakaoRouteClient · MessageSender · FcmClient   (바깥 호출)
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

번호는 제출한 API 명세서의 번호입니다. 12/3 뒤에 더한 API 는 9번의 "더한 API" 표에 따로 적었습니다.

## 7. 아직 설정이 필요한 것 (코드는 있음)

`application.yml` 의 `sumteo:` 아래. 값은 `.env` 에 넣습니다.

- **LLM**: `LLM_BASE_URL` · `LLM_API_KEY` (OpenAI 호환). 비우면 ① 열 이름은 사전만, ② 비고는 규칙만, ③ 안내문은 기본 문장.
- **공공데이터포털 키**: `DATA_GO_KR_KEY` (Encoding · Decoding 어느 쪽이든). 비우면 CSV 올리기·관리자 발효로만. 기상특보 · 대기질은 실제 인증키로 호출해 확인했고, 조회 → 발효 → 해제의 길 전체는 자동 점검에서 응답을 흉내 낸 가짜 서버로 확인합니다.
- **FCM**: `sumteo.sender.fcm-service-account-file`. 보호자 앱이 아직 웹앱이라 시연은 MOCK 또는 EMAIL.
- **메일(시연)**: `SUMTEO_DEMO_GUARDIAN_CHANNEL=EMAIL` 과 `SMTP_*` 를 넣으면 보호자 알림과 부모님 문자(같은 문장 + 링크)가 `SMTP_TEST_TO` 주소로 실제로 갑니다. 제목으로 누구에게 가는 어떤 알림인지 구분합니다.
- **카카오**: 지도와 주소 검색은 `static/config.js` 의 JavaScript 키, 걸어가는 길 계산은 `.env` 의 `KAKAO_REST_KEY`. REST 키를 비우면 도보 시간을 직선거리로 어림합니다.
- **region 표**: 시군구 코드는 2026년 7월 개편 뒤 값으로 맞췄습니다(이슈 #4). 군·구별 특보구역 코드와 측정소 이름은 확인해서 채워야 합니다.

## 8. 수업 예제와 다르게 둔 곳

| | 수업 예제 | 숨터 | 이유 |
|---|---|---|---|
| DB | PostgreSQL | MySQL | 제출한 DDL v6.7 을 바꾸지 않으려고 |
| 목록 주소 | `POST /xxx/list?page&limit` | `GET /xxx` | 제출한 API 명세서의 주소 그대로 |
| 엔티티 부모 | `BaseEntity`(created_by 등 4칸) | `BaseCreatedEntity`(created_at) | DDL 에 그 칸들이 없어서 |
| 폴더 | 10개 | + `client` · `scheduler` | 바깥 호출 · 스스로 도는 일의 자리 |

## 9. 최종 제출(12/3) — 배포 주소와 달라진 점

### 배포

| | 주소 |
|---|---|
| 서비스 | https://sumteo.eskr.co.kr |
| API 문서(Swagger) | https://sumteo.eskr.co.kr/swagger-ui.html |
| 관리자 · 보호자 화면 | `/admin/` · `/app/` |

- 도메인 `eskr.co.kr` 을 등록해 Cloudflare 에 연결했습니다. 학교·외부망 어디서든 위 주소로 접속됩니다.
- 수업 서버 대신 **팀장 집의 NAS(Docker)** 에 올렸습니다. 컨테이너 4개: `api`(이 프로젝트의 jar) · `db`(MySQL 8.0) · `tunnel`(Cloudflare Tunnel) · `watchtower`(새 이미지가 나오면 받아서 다시 띄움).
- 공유기 포트를 열지 않고, NAS 가 Cloudflare 로 먼저 연결하는 터널 하나로만 들어옵니다. DB 포트는 어디에도 열지 않았습니다.
- 서버에서는 빌드하지 않고 jar 를 실행만 합니다 (루트의 `Dockerfile`). jar 와 이미지는 GitHub Actions 가 만듭니다. PC 에서 직접 만들 때는 `.\gradlew bootJar`.
- 터널이 https 를 http 로 바꿔 넘기므로 배포 환경 변수에 `SERVER_FORWARD_HEADERS_STRATEGY=framework`, `CORS_ALLOWED_ORIGINS=https://sumteo.eskr.co.kr` 를 넣었습니다 (없으면 로그인이 `403 Invalid CORS request`).

### 11/26 이후 달라진 것

| 무엇 | 내용 |
|---|---|
| 쉼터 공공 API | 제공처가 공공데이터포털이 아니라 **재난안전데이터공유플랫폼**(safetydata.go.kr)이었습니다. 무더위쉼터 `DSSP-IF-10942` · 한파쉼터 `DSSP-IF-10804`, 인증키가 API 마다 따로(`SAFETY_HEAT_KEY` · `SAFETY_COLD_KEY`). 전국 자료를 쪽 단위로 받아 "인천광역시" 줄만 남깁니다 |
| 공공 API 실제 응답 | 기상특보 · 대기질 · 무더위쉼터는 **실제 인증키로 호출해 확인**했습니다. 대기질은 개발계정 하루 500건 한도 때문에 조회 주기를 60분으로 뒀습니다 |
| 주소 검색 (추가) | 부모님 집 위치를 위도·경도 대신 **도로명·지번 주소로 검색**합니다 (카카오 우편번호 서비스 + 지도 SDK 의 주소→좌표 변환). 키는 `static/config.js` 의 JavaScript 키 |
| 사용자 관리 (추가) | 관리자 화면에 사용자 목록 · 상세 · 정보 수정. API 3개 추가: `GET /admin/users` · `GET /admin/users/{userId}` · `PUT /admin/users/{userId}/profile` |
| 화면 | 관리자 · 보호자 화면을 다시 디자인했습니다. 데이터 수집 결과를 카드(받은 줄 · 정상 · 확인필요 · 격리)로 보여 줍니다 |
| 지역 이름 | 2026년 7월 행정구역 개편에 맞춰 `서구` → `서해구` |
| LLM 연결 | Gemini(OpenAI 호환 주소)를 연결했습니다. 안내문을 LLM 이 쓰고, 주지 않은 시각·거리·시설 이름이 섞이면 버리고 기본 문장으로 대체합니다. 호출마다 입력·출력·검사 결과가 **LLM 기록**에 남습니다. 키는 `.env` 에만 둡니다 |
| 특보 해제 | 관리자 **특보·안내** 목록에서 발효 중인 줄의 **특보 해제** 버튼으로 바로 해제합니다 |
| 자동 배포 | `main` 에 올리면 GitHub Actions 가 jar · Docker 이미지를 만들어 GHCR 에 올리고, NAS 가 새 이미지를 받아 다시 띄웁니다 |

### 12/3 제출 뒤에 달라진 것 (12/5 ~ 12/7)

DDL v6.7, 제출한 API 의 주소, 교수님 폴더 구조는 그대로입니다. 뺀 기능은 없고, 아래는 모두 더하거나 고친 것입니다.
팀원이 서비스를 직접 써 보고 깃허브 이슈로 올린 지적(이슈 #1 ~ #3)도 여기에 들어 있습니다.

**추천 — 닫힌 곳, 못 들어가는 곳으로 모르고 보내지 않기**

| 무엇 | 내용 |
|---|---|
| 조건부 안내 | 집에서 직선 360m 안에 바로 추천할 곳(누구나 이용 · 지금 열림)이 하나도 없을 때만 씁니다. ① 누구나 이용하지만 운영시간을 모르는 곳을 "지금 열려 있는지는 확인되지 않았어요"와 함께 안내하고, ② 그것도 없으면 회원제 경로당을 "회원이 아니면 이용이 어려울 수 있어요"와 함께 안내합니다. 닫힌 것이 확인된 곳은 뺍니다. 이때 안내문은 LLM 이 쓰지 않고 기본 문장으로 고정합니다(경고 문구가 빠지면 안 되므로). 기록은 `SELECTED` + `reason_codes`, 응답 후보에 `conditional` · `memberOnly` 추가 (`RecommendationService` 판정 8-1 · 8-2) |
| 같은 장소는 한 번만 | 공공데이터에 같은 건물이 이름만 달리 두 번 올라온 경우가 있었습니다(같은 주소의 은행 지점 두 줄). 먼저 고른 곳과 30m 안이거나 주소가 같으면 같은 장소로 보고 뺍니다. 빠진 쪽의 이유는 `SAME_PLACE` |
| 요일별 연장 시각 (이슈 #3) | 비고가 "(평일) 09~21, (주말, 공휴일) 10~18"처럼 요일을 나눠 적었으면 연장 마감 시각을 요일마다 한 줄씩 저장하고, 추천도 그 날 요일의 줄만 봅니다. 전에는 한 줄로 저장해 주말에도 평일 시각(21시)을 적용할 수 있었습니다 |
| 휴관 · 미운영이 적힌 쉼터 | 비고에 "월요일 휴관", "공휴일 휴무"처럼 쉬는 날이 적혀 있으면 그 날만 닫힌 것으로 봅니다. 요일 없이 "미운영"이라고만 적힌 곳은 운영시간을 "확인 필요"로 내려 바로 추천에서 뺍니다(조건부 안내로만 남음). 쉬는 요일은 시간표 근거 앞에 `[쉬는 날 월]`로 적어 두고 읽습니다. DDL 의 요일 구분이 평일 · 토 · 일 · 공휴일뿐이라 월요일을 따로 담을 칸이 없어서 택한 방법입니다 |
| 평소에도 보이는 "댁 근처 쉼터" | 보호자 첫 화면의 부모님 카드에, 특보가 없는 날에도 댁 근처에서 안내할 수 있는 쉼터를 무더위 · 한파로 나눠 보여 줍니다(바로 안내 N곳 · 조건부 N곳 · 가장 가까운 곳). 추천 기록은 남기지 않습니다 |
| 거리 표현 | 화면의 "걸어서 10분(360m) 안"을 "직선 360m 안"으로 고쳤습니다. 실제 길은 더 길 수 있어 곳마다 걸어서 몇 분인지를 따로 보여 줍니다 |

**지도 · 길**

| 무엇 | 내용 |
|---|---|
| 카카오맵 | 지도 세 곳(부모님 링크 화면 · 보호자 화면 · 관리자 쉼터 지도)을 카카오맵으로 바꿨습니다. 카카오에 등록하지 않은 주소에서 열리면 전의 Leaflet + OpenStreetMap 으로 그립니다 (`common.js` 의 `openMap`) |
| 걸어서 몇 분 | 카카오 도보 경로 API 로 추천 쉼터까지 길 거리와 시간을 받고, 카카오 시간과 어르신 걸음(분속 48m) 시간 가운데 긴 쪽을 보여 줍니다. 키가 없거나 실패하거나 하루 900건을 넘으면 직선거리 × 1.3 ÷ 48 로 어림합니다. 응답 후보에 `walkDistanceM` · `walkMinutes` 추가 (`client/KakaoRouteClient` · `service/WalkRouteService`) |
| 길찾기 | 추천 쉼터마다 "길찾기 (카카오맵)" 버튼. 도착지만 넘기고 출발지는 카카오맵이 휴대폰의 현재 위치로 잡습니다 |
| 보호자 알림의 거리 | 길 기준 값을 받았을 때는 "약 302m"(직선) 대신 "걸어서 약 10분(길 따라 448m)"로 적습니다. 기본 문장 · LLM 에 주는 사실 · 받은 문장 검사가 같은 값을 씁니다 (`MessageService.withWalk`) |

**쉼터 데이터 · LLM② (비고 해석)**

| 무엇 | 내용 |
|---|---|
| 자동 수집 | 무더위쉼터 · 한파쉼터를 매일 04:30 에 자동으로 받습니다 (`sumteo.public-data.shelter-cron`, `"-"` 이면 끔). 관리자 "받기" 버튼도 그대로 됩니다 |
| LLM② 호출 줄이기 (이슈 #3) | 12/7 새벽 첫 수집에서 같은 비고 문장을 쉼터마다 따로 물어 LLM 의 분당 호출 한도(429)에 걸렸습니다. 지금은 같은 문장은 한 번만 묻고(띄어쓰기만 다른 문장 포함), 한 번 읽은 답과 읽지 못한 문장을 기억해 다시 묻지 않으며, 호출 사이에 4.5초를 둡니다. LLM 이 429 로 답하면 그 수집에서는 더 부르지 않습니다. 기억은 `shelter_schedule.evidence_text` 와 `llm_execution` 을 읽어서 하므로 표를 더하지 않았습니다 |
| 비고 규칙 넓히기 | 실서버의 LLM 기록에서 본 문장 꼴을 규칙에 더했습니다: "(평일) 09~21", "평일에는 야간(18시~23시)", "평일 기준 10:00 ~ 18:00". 규칙으로 읽히면 LLM 을 부르지 않습니다. LLM 이 "24:00"으로 답하면 형식 오류로 떨어지던 것도 23:59 로 읽습니다 |
| 비고 다시 읽기 | 수집은 내용이 바뀐 줄만 다시 읽으므로, 그때 못 읽은 비고가 그대로 남았습니다. 매일 수집 뒤에 이미 들어온 쉼터의 비고를 다시 읽습니다. 규칙으로 읽히는 문장은 전부, 나머지는 LLM② 를 하루 30번까지. 관리자 데이터 수집 화면의 "비고 다시 읽기" 버튼으로도 돌립니다 |
| 목록 쪽 넘김 | 원문 기록(최근 100건만 보이던 것)과 쉼터 목록(앞 300곳만 보이던 것)을 한 쪽에 100건씩 끝까지 넘겨 봅니다 |

**관리자 화면**

| 무엇 | 내용 |
|---|---|
| 쉼터 지도 | 쉼터마다 추천 반경(360m)의 원을 그려 안내가 닿지 않는 곳을 봅니다. 초록(바로 추천) · 주황(조건부 안내) · 회색(안내 안 함), 빠지는 이유별 개수, 첫 화면은 인천 본토 |
| 쉼터 목록 | 지역으로 거르고 지역순 · 운영시간 확인된 곳 먼저 · 수용 인원 많은 순으로 정렬. "휴관·미운영 적힌 곳만" 거르기 |
| 안내 한 건의 처리 순서 | 안내 상세 맨 위에 특보 → 추천 → 안내문 → 발송 → 열람 → 2차 알림 → 종료를 한 줄로 보여 줍니다 |
| 발송 관리 (이슈 #1) | "받는 사람"을 풀어서 보여 주고(호칭 · 가린 전화번호 · 어느 가족), 날짜와 받는 사람(부모님 문자 / 보호자 알림)으로 거릅니다. 안내 한 건에서 부모님 문자 1건과 보호자마다 알림 1건이 나간다는 설명을 위에 둡니다 |
| 사용자 관리 | 목록에 가린 전화번호와 번호 검색. 이름 · 전화번호를 고칠 때 회원가입과 같은 규칙(한 번호 한 계정, 보호자는 번호를 비울 수 없음). 연결된 부모님 정보는 보기 전용 |
| 계정 삭제 | 삭제 버튼을 누르면 함께 지워지는 것을 보여 주며 한 번 더 묻습니다. 그 보호자만 모시던 부모님은 안내 · 추천 · 발송 기록과 함께 지우고, 다른 보호자가 있는 부모님은 남깁니다. 본인과 관리자 계정은 지울 수 없습니다 |

**가입 · 로그인 · 보호자 화면**

| 무엇 | 내용 |
|---|---|
| 가입 규칙 | 아이디 중복 확인 버튼 · 비밀번호(8자 이상 + 영문 대문자나 특수문자, 전화번호를 넣을 수 없음, 확인 칸) · 이름(한글 2~10자 또는 영문 2~20자) · 휴대전화(필수, 자동 하이픈, 한 번호로는 계정 하나). 화면과 서버가 같은 규칙으로 검사합니다 |
| 개인정보 동의 | 가입 화면에 수집·이용 동의(목적 · 항목 · 보유 기간 · 거부할 권리)와 필수 체크. 동의 여부는 화면에서만 확인하고 DB 에 따로 저장하지 않습니다(DDL 을 바꾸지 않으려고) |
| 로그인 화면 하나로 | 로그인 화면은 `/app/` 하나이고, 로그인하면 계정 역할에 맞는 화면으로 갑니다. `/admin/` 에 로그인 없이 들어오면 로그인 화면으로 보냅니다 |
| 호칭 · 관계 | 부모님 호칭과 "나는 이분의 …"을 자유 입력에서 선택 상자로 바꿨습니다. 서버도 목록 밖의 값을 받지 않습니다 (`constant/FamilyLabel`) |
| 안내 진행 표시 (이슈 #2) | 부모님이 링크를 열지 않은 채 2차 알림 · 종료로 넘어간 안내는 회색 점 대신 "부모님이 링크를 열지 않으심"으로 적고, 일어난 순서대로 보여 줍니다 |
| 2차 알림 시간 표시 | 화면과 2차 알림 문장의 "30분"을 직접 적지 않고 서버 설정값(`escalate-minutes`)을 씁니다. 시연 서버는 이 값을 짧게 두는데, 전에는 그래도 "30분 동안"이라고 나왔습니다 |
| 그 밖 | 비밀번호 보기 버튼, 없는 주소로 들어왔을 때의 안내 화면(`static/error/404.html`), 설정 화면의 기기 토큰 칸을 개발자용으로 접기, 로그인 화면에 `falsefalse` 가 찍히던 버그 |

**실서버에서 시연을 끝까지 돌려 보고 고친 것 (12/7)**

| 무엇 | 내용 |
|---|---|
| 2차 알림 문장 | LLM 이 쓴 2차 알림이 "부모님께 문자가 갔으니 전화해 주세요"로 1차와 같았고, "아직 열지 않으셨다"는 말이 없었습니다. 2차 알림용 지시를 따로 두고, 그 말이 없는 문장은 떨어뜨려 기본 문장("○분 동안 안내를 열지 않으셨어요")을 씁니다 |
| 부모님 문자 | 쉼터가 3곳이면 LLM 이 90자 안에 다 적지 못해 한두 곳을 빼먹고 검사에 떨어졌습니다. 기본 문장과 같이 가장 가까운 한 곳만 적고 나머지는 "그 밖에 N곳"으로 알리게 했습니다. 전부는 링크의 지도에 나옵니다 |
| 실패 사유 | 준 사실을 빠뜨린 것(사실 누락)과 준 적 없는 사실을 쓴 것(없는 사실 사용)을 LLM 기록에서 나눠 적습니다 |
| 걸어서 몇 분 | 같은 안내인데 부모님 화면은 길 기준 14분, 보호자 · 관리자의 안내 상세는 직선 어림 6분으로 달랐습니다. 안내 상세도 길 기준 값을 씁니다 |
| 걸어서 20분 넘는 곳 | 직선으로는 360m 안인데 길이 돌아가 걸어서 14분(642m)인 곳이 3순위로 나왔습니다. 추천을 돌리기 전에 가까운 쉼터들까지의 길 시간을 미리 받아 두고(카카오 도보 경로, 트랜잭션 밖), 20분을 넘는 곳은 추천에서 뺍니다(`WALK_TOO_FAR`, 설정 `max-walk-minutes`). 길 시간을 못 받으면 전처럼 직선거리로만 판정합니다 |
| 샘플 쉼터 | 시드로 넣은 시연용 샘플 8곳이 실서버에서 실제 자료와 섞여 1순위로 추천되고, 같은 건물의 진짜 자료를 "같은 장소"로 밀어냈습니다. 실제 자료가 들어와 있으면 서버가 켜질 때(그리고 매일 수집 뒤) 샘플을 내립니다. 자동 점검과 처음 켠 PC 에서는 그대로 씁니다 |
| 부모님 화면의 순서 | 링크를 열면 맨 위에 "내 위치로 다시 찾기" 단추가 먼저 나오고 쉼터는 그 아래였습니다. 가장 가까운 쉼터 한 곳(이름 · 몇 시까지 · 걸어서 몇 분 · "여기로 가는 길 보기" 큰 단추)을 맨 위에 두고, 지도 → 다른 곳 → 내 위치로 다시 찾기 → 전화 안내 순으로 바꿨습니다 |
| 메일로 실제 받기 | 기획안 F10 의 "메일 1채널 실발송"을 실서버에서 켰습니다. 보호자 알림(1차 · 2차 · 해제)이 메일로 실제 도착하는 것을 확인했습니다. 실제 문자는 보낼 수 없어, 부모님 문자도 같은 문장과 링크 그대로 시험 메일로 함께 보내 받는 화면을 보여 줍니다. 제목은 "[숨터] 부모님께 가는 문자 (어머니) · 1차 안내"처럼 받는 사람 · 어느 부모님 건인지 · 종류가 보이게 했습니다 |
| 조사 "이/가" | 메일로 받아 보니 부모님 문자에 "만수1동행정복지센터이/가"가 그대로 나왔습니다. LLM 이 지시문의 예시를 베낀 것이라, 받침은 서버가 보고 조사까지 붙인 이름을 지시문에 넣고, "이/가"처럼 고르지 않은 문장은 떨어뜨려 기본 문장을 씁니다 |
| 평소 카드의 "가장 가까운 곳" | 보호자 첫 화면의 카드는 직선거리로, 특보 때 문자는 걷는 거리로 골라서 서로 다른 쉼터를 가장 가깝다고 했습니다(직선 42m · 길 325m 인 곳). 카드도 추천과 같은 기준으로 고르고 실제 길 시간을 보여 줍니다. 관리자 안내 상세의 표에는 직선거리 옆에 길 거리를 함께 적었습니다 |
| 집 위치가 없는 부모님 | 보호자 알림에 "집 위치가 등록되지 않아 쉼터는 안내하지 못했어요. 부모님 정보에서 집 위치를 등록해 주세요"를 넣었습니다. 부모님 문자의 "아래 지도에서 찾아보세요"는 실제 화면에 맞게 "'지금 내 위치로 찾기'를 누르시면"으로 고쳤습니다 |

**기준 데이터 (이슈 #4)**

| 무엇 | 내용 |
|---|---|
| 시군구 코드 | 시드의 임시값(`IC-JMP` · `IC-YJ` · `IC-GD`)과 옛 서구 코드를 개편 뒤 코드로 바꿨습니다: 제물포구 28125 · 영종구 28155 · 서해구 28275 · 검단구 28290. 이 코드는 지역 목록 응답과 특보 식별 키에만 쓰여서 안내 · 추천 동작은 그대로입니다. 이미 돌고 있는 DB 는 서버가 켜질 때 한 번 맞춥니다 |

**더한 API** (기존 API 의 주소와 동작은 그대로입니다)

| API | 쓰임 |
|---|---|
| `GET /users/check-id?userId=` | 아이디 중복 확인 (인증 불필요) |
| `GET /recommendations/coverage?elderId=` | 평소의 "댁 근처 쉼터" 개수 |
| `GET /shelters/count` | 쉼터 목록의 전체 수 (쪽 넘김) |
| `GET /shelters/points` | 관리자 지도에 찍을 쉼터 위치 |
| `POST /shelters/schedule/refresh` | 비고 다시 읽기 (ADMIN) |
| `GET /sources/fetch-status` | 자동 수집 시각과 마지막 수집 결과 |
| `GET /admin/users` · `GET /admin/users/{userId}` · `PUT /admin/users/{userId}/profile` · `DELETE /admin/users/{userId}` | 사용자 목록 · 상세 · 수정 · 삭제 |

| 기존 API 에 늘어난 것 | 내용 |
|---|---|
| `GET /shelters` | `sort` · `page` · `closure` |
| `GET /sources/records` | `page`, 응답에 `page` · `size` · `total` |
| `GET /notifications` | `date` · `recipientType`, 응답에 `recipientName` · `recipientDetail` · `familyNote` |
| 추천 응답의 후보 | `conditional` · `memberOnly` · `walkDistanceM` · `walkMinutes` |
| `GET /health` | `escalateMinutes` |

### 다른 방법으로 대신한 것

- **실제 문자(SMS) → 메일**: 문자 공급자 연동 대신, 문자와 같은 문장과 링크를 메일로 보냅니다.
- **보호자 앱 알림(FCM) → 메일**: 보호자 화면이 웹앱이라 푸시 대신 메일로 실제 발송을 확인했습니다. FCM 발송 코드는 들어 있습니다.
- **특일(공휴일) API → 설정의 공휴일 목록**: API 호출이 실패하면 설정 파일의 공휴일 목록으로 판단합니다.
- **문자 인증 → 한 번호 한 계정**: 본인 확인 문자 대신 "한 번호로는 계정 하나"로 막습니다.
- **길 시간을 못 받으면 → 직선거리**: 추천은 직선 360m 로 고른 뒤, 길 시간을 받았을 때만 걸어서 20분 넘는 곳을 뺍니다. 카카오 키가 없거나 하루 한도를 넘으면 직선거리로만 판정합니다.
- **격주 휴무 → 매주 휴무로**: "둘째 · 넷째 일요일 휴무" 같은 문장은 매주 그 요일을 쉬는 것으로 읽습니다. 열려 있는 날에도 추천하지 않는 쪽입니다.
- **주소가 없는 줄 · 행정구역 코드(ARCD)로 지역 정하기** (이슈 #4): 무더위쉼터 원문에서 인천 코드(ARCD)인 1,104건 가운데 12건은 도로명 · 지번 주소가 비어 있습니다. 좌표는 있지만 주소와 맞는지 확인할 수 없어 받지 않습니다(주소에 "인천광역시"가 있는 줄만 받습니다). 지역은 코드가 아니라 주소의 군 · 구 이름으로 정합니다. 개편으로 옛 중구 · 서구가 둘로 나뉘어 옛 코드만으로는 어느 구인지 정할 수 없기 때문입니다.
- 교수님 코드 중 `BaseEntity` 류는 제출한 DDL 을 바꾸지 않으려고 넣지 않았습니다 (8번 표).
