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

화면은 3개입니다.

| 화면 | 주소 | 누가 | 하는 일 |
|---|---|---|---|
| 관리자 콘솔 | `/admin/` (`admin` / `admin1234`) | 시연자 | 왼쪽 메뉴: 운영 현황 · 특보·안내 · 발송 관리 · 사용자 관리 · 쉼터 · 데이터 수집 · LLM 기록 |
| 보호자 화면 | `/` (`daughter` / `guardian1234`) | 자녀 | 부모님 등록(주소로 찾기 · 지도에서 고르기), 안내 내역 |
| 부모님 화면 | 문자 속 `/w/…` 링크 | 부모님 | 가까운 쉼터 목록·지도 (로그인 없음) |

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

## 9. 최종 제출(12/3) — 배포 주소와 달라진 점

### 배포

| | 주소 |
|---|---|
| 서비스 | https://sumteo.eskr.co.kr |
| API 문서(Swagger) | https://sumteo.eskr.co.kr/swagger-ui.html |
| 관리자 · 보호자 화면 | `/admin/` · `/app/` |

- 도메인 `eskr.co.kr` 을 등록해 Cloudflare 에 연결했습니다. 학교·외부망 어디서든 위 주소로 접속됩니다.
- 수업 서버 대신 **팀장 집의 NAS(Docker)** 에 올렸습니다. 컨테이너 3개: `api`(이 프로젝트의 jar) · `db`(MySQL 8.0) · `tunnel`(Cloudflare Tunnel).
- 공유기 포트를 열지 않고, NAS 가 Cloudflare 로 먼저 연결하는 터널 하나로만 들어옵니다. DB 포트는 어디에도 열지 않았습니다.
- 빌드는 PC 에서(`.\gradlew bootJar`), 서버에서는 jar 를 실행만 합니다 (루트의 `Dockerfile`).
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

### 12/5 에 더한 것 (제출 뒤 주말 수정)

| 무엇 | 내용 |
|---|---|
| 아이디 중복 확인 (추가) | 가입 화면의 **중복 확인** 버튼. API 1개 추가: `GET /users/check-id?userId=…` → `{ userId, available }` (인증 불필요) |
| 가입 규칙 | 비밀번호: 8자 이상 + 영문 대문자나 특수문자 하나 이상, 전화번호(전체·뒤 8자리)를 넣을 수 없음, 확인 칸에 한 번 더 입력 · 이름: 한글 2~10자 또는 영문 2~20자(섞어 쓸 수 없음) · 전화번호: 필수, 휴대전화 형식, 한 번호로는 계정 하나만(이미 가입된 번호면 409 `DUPLICATED_PHONE`). 화면과 서버(`SignupRequestDto` · `UserService.signup`)가 같은 규칙으로 검사하고, 화면은 칸을 떠날 때마다 그 칸 아래에 사유를 적습니다. 이미 있는 계정에는 영향이 없습니다 |
| 전화번호 칸 | 숫자만 쳐도 `010-1234-5678` 모양이 되고 11자리를 넘겨 칠 수 없습니다 (가입 · 부모님 등록 · 수정 · 연결 요청) |
| 비밀번호 보기 | 보호자 · 관리자 로그인 화면의 비밀번호 칸에 **보기 / 숨기기** 버튼 |
| 개인정보 동의 | 가입 화면에 개인정보 수집·이용 동의(목적 · 항목 · 보유 기간 · 거부할 권리)와 필수 체크. 동의 여부는 화면에서만 확인하고 DB 에 따로 저장하지 않습니다(DDL 을 바꾸지 않으려고). 부모님 등록 화면에는 전화번호를 무엇에 쓰는지 한 줄 |
| 없는 주소 안내 | 브라우저 주소창으로 없는 주소에 들어오면 JSON 대신 안내 화면(`static/error/404.html`)을 보여 줍니다. API 호출 · Swagger 의 응답은 전과 같습니다 |
| 화면 버그 | 보호자 로그인 화면에 `falsefalse` 가 찍히던 것을 고쳤습니다 |
| 사용자 관리 | 목록에 전화번호(가운데를 가린 `010-****-5678`)를 보여 주고, 검색창에 번호를 넣어도 찾습니다. 동명이인을 상세를 열지 않고 가릴 수 있습니다. 목록 응답에 `phoneMasked` 가 하나 늘었습니다 |
| 쉼터 자동 수집 | 무더위쉼터 · 한파쉼터를 매일 04:30 에 자동으로 받습니다 (`sumteo.public-data.shelter-cron`, `"-"` 이면 끔). 관리자 "받기" 버튼은 그대로 됩니다. 데이터 수집 화면에 자동 수집 시각과 마지막 수집 결과가 나옵니다. API 1개 추가: `GET /sources/fetch-status` |
| 쉼터 지도 | 관리자 쉼터 메뉴에 **지도** 보기. 쉼터마다 추천 반경(360m)의 원을 그려, 안내가 닿지 않는 빈 곳을 한눈에 봅니다. 초록 = 추천에 쓰이는 쉼터, 회색 = 운영시간 미상 등으로 지금은 빠지는 쉼터. API 1개 추가: `GET /shelters/points` |
| 쉼터 목록 | 지역으로 거르고, 지역순 · 운영시간 확인된 곳 먼저 · 수용 인원 많은 순으로 정렬 (`GET /shelters` 에 `sort` 추가) |
| 발송 관리 | "받는 사람"을 풀어서 보여 줍니다 — 부모님이면 호칭 + 가린 전화번호 + 보호자 이름, 보호자면 이름 + 아이디 + "어머니의 자녀". 발송 목록 응답에 `recipientName` · `recipientDetail` · `familyNote` 추가 |
| 호칭 · 관계 | 부모님 호칭과 "나는 이분의 …"을 자유 입력에서 **선택 상자**로 (목록에 없으면 어르신 · 기타). 서버도 목록 밖의 값을 받지 않습니다 (`constant/FamilyLabel`). 예전에 자유롭게 적은 값은 남아 있고, 고칠 때 목록에서 다시 고릅니다 |
| 지도 범례 · 첫 화면 (12/6) | 쉼터 지도에 **빠지는 이유별 개수**(회원제 · 이용 대상 미상 · 운영시간 미상 · 좌표 의심)를 적고, 첫 화면을 인천 본토로 맞췄습니다. "섬까지 전체 보기" 버튼으로 옹진군까지 볼 수 있습니다 |
| 로그인 화면 하나로 (12/6) | 로그인 화면은 `/app/` 하나입니다(로그인 전에는 "보호자" 표시 없음). 로그인하면 계정 역할에 맞는 화면으로 갑니다 (관리자 → `/admin/`, 보호자 → `/app/`). `/admin/` 에 로그인 없이 들어오면 로그인 화면으로 보냅니다. 관리자 계정으로 보호자 화면을 쓰던 것을 막았습니다 |
| 회원제 경로당 조건부 안내 (12/6) | 반경 360m 안에 **누구나 갈 수 있는 쉼터가 하나도 없을 때만**, 회원제 경로당을 "회원이 아니면 이용이 어려울 수 있어요"와 함께 안내합니다(닫힌 것이 확인된 곳은 제외, 운영시간을 모르면 "여는 시간 미확인"). 기록은 `SELECTED` + `reason_codes = MEMBER_ONLY[,HOURS_UNKNOWN]`, 응답에 `conditional` 하나 추가. 이 경우 안내문은 LLM 이 아니라 기본 문장을 씁니다. 그래도 없으면 전처럼 "찾지 못했어요 + 확인 전화 부탁". DDL 변경 없음 (`RecommendationService` 판정 8) |
| 조건부 안내 순서 (12/7) | 바로 추천할 곳이 없을 때 **① 누구나 이용 + 운영시간 모름**("지금 열려 있는지는 확인되지 않았어요")을 먼저 안내하고, 그것도 없을 때만 **② 회원제 경로당**을 안내합니다. 전에는 더 가까운 공개 쉼터(운영시간 모름)를 두고 회원제를 안내했습니다. 응답 후보에 `memberOnly` 추가 (`RecommendationService` 판정 8-1 · 8-2) |
| 목록 쪽 넘김 (12/7) | 관리자 **원문 기록**(최근 100건만 보이던 것)과 **쉼터 목록**(앞 300곳만 보이던 것)을 한 쪽에 100건씩 끝까지 넘겨 볼 수 있습니다. `GET /sources/records` 에 `page` 와 응답 `page · size · total` 추가, `GET /shelters` 에 `page`, 새 `GET /shelters/count`. 기존 호출(쪽 번호 없이)은 전과 같이 동작 |
| 관리자의 사용자 수정 규칙 (12/7) | 관리자 화면에서 사용자 이름·전화번호를 고칠 때도 **회원가입과 같은 규칙**을 적용합니다: 이름(한글 2~10자 또는 영문), 휴대전화 형식 · 자동 하이픈 · 13자 제한, 한 번호 한 계정(409 `DUPLICATED_PHONE`), 보호자는 번호를 비울 수 없음. 전에는 `010-0000-0000654654` 같은 값도 저장됐습니다. 이 수정 기능은 본인이 요청한 오타·번호 변경을 대신 고치는 용도입니다 |
| 계정 삭제 · 부모님 정보 보기 (12/7) | 관리자 사용자 목록에 **삭제** 버튼(관리자 계정 제외). 바로 지우지 않고 "무엇이 함께 지워지는지"를 보여 주며 한 번 더 묻습니다. 이 보호자만 모시던 부모님은 안내·추천·발송 기록과 함께 지우고, 다른 보호자가 있는 부모님은 남깁니다 (`DELETE /admin/users/{userId}`, `AdminService.deleteUser`). 사용자 상세의 부모님 연결 표에 가린 전화번호 · 문자 동의 · 집 위치 등록 여부 · 다른 보호자 수를 보기 전용으로 추가 |
| 평소에도 보이는 "댁 근처 쉼터" (12/7) | 보호자 첫 화면의 부모님 카드에, 특보가 없는 날에도 "댁에서 걸어서 10분 안에 특보 때 안내할 수 있는 쉼터"를 무더위 · 한파로 나눠 보여 줍니다(바로 안내 N곳 / 조건부 N곳 / 없음 + 가장 가까운 곳). 전에는 "현재 진행 중인 안내가 없어요"만 나왔습니다 (`GET /recommendations/coverage?elderId=`, 추천 기록은 남기지 않음) |
| 안내 한 건의 처리 순서 (12/7) | 관리자 안내 상세 맨 위에 **특보 → 추천 → 안내문 → 발송 → 열람 → 2차 알림 → 종료**를 한 줄로 보여 줍니다(선정 몇 곳·제외 몇 곳과 주된 이유, 문장이 기본 문장인지 LLM 인지, 각 시각). 아래 표에 흩어져 있던 사실을 모은 것으로 새 API 는 없습니다 |
| 같은 장소는 한 번만 (12/7) | 공공데이터에 같은 건물이 이름만 달리해 두 번 올라온 경우(예: "신한은행인천영업부금융센터" · "(신한은행)인천영업부금융센터지점"), 추천 2 · 3위에 같은 곳이 또 나오던 것을 먼저 고른 쪽만 남깁니다 (30m 안이거나 주소가 같으면 같은 장소, 빠진 쪽은 `SAME_PLACE`). 화면의 "걸어서 10분(360m) 안"은 "직선 360m 안"으로 고쳤습니다 — 실제 길은 더 길 수 있어 곳마다 걸어서 몇 분을 함께 보여 줍니다 |
| 보호자 설정 정리 (12/7) | 설정 화면의 "FCM 기기 토큰" 입력 칸을 "개발자용"으로 접어 두고, 알림 받는 방법 안내를 앞에 둡니다 |
| 요일별 연장 시각 (12/7 · 이슈 #3) | 비고가 "(평일) 09~21, (주말, 공휴일) 10~18"처럼 요일을 나눠 적었으면 연장 마감 시각을 **요일마다 한 줄씩** 저장하고, 추천도 그 날 요일의 줄만 봅니다. 전에는 한 줄로 저장해 주말에도 평일 시각(21시)을 적용할 수 있었습니다. 이 꼴은 규칙으로 읽으므로 LLM② 를 부르지 않습니다. DDL 변경 없음 (`shelter_schedule.day_code` 를 그대로 사용) |
| LLM② 사용량 아끼기 (12/7 · 이슈 #3) | 수집 한 번에서 같은 비고 문장은 한 번만 묻고 답을 다시 씁니다. LLM 이 사용량 초과(429)로 답하면 그 수집에서는 더 부르지 않고 미상으로 둡니다(`LIMIT_REACHED` 로 기록) |
| 읽은 비고는 다시 묻지 않기 (12/7 · 이슈 #3) | LLM② 가 한 번 읽어 시간표에 넣은 문장은 다음 수집에서도 그 답을 다시 씁니다(띄어쓰기만 다른 문장 포함. 숫자가 다르면 다른 문장). 읽지 못한 문장도 기억해 다시 묻지 않습니다. DDL 변경 없음 (`shelter_schedule.evidence_text` · `llm_execution` 을 읽어서 판단) |
| 못 읽은 비고 다시 읽기 (12/7 · 이슈 #3) | 매일 수집 뒤에, 이미 들어온 쉼터의 비고를 다시 읽습니다. 규칙으로 읽히는 문장은 전부(무료), 못 읽는 문장은 LLM② 를 하루 30번까지(`remark-retry-limit`). 관리자 데이터 수집 탭의 "비고 다시 읽기" 버튼 = `POST /shelters/schedule/refresh` (추가) |
| 비고 규칙 넓히기 (12/7) | 실서버 LLM 기록에서 본 실제 문장 꼴을 규칙에 더했습니다: "평일에는 야간(18시~23시)", "평일 기준 10:00 ~ 18:00"처럼 요일 말과 시각 사이에 다른 말이 낀 꼴. LLM 이 "24:00"으로 답하면 형식 오류로 떨어지던 것도 23:59 로 읽게 고쳤습니다 |
| 휴관·미운영이 적힌 쉼터 (12/7) | 비고에 "휴관 · 미운영 · 운영 중단 · 폐쇄"가 있으면 시간표를 읽었더라도 운영시간을 "확인 필요"로 내려 **바로 추천에서 뺍니다**(조건부 안내로만 남음). 실제 원문: "월요일 휴관으로 월요일은 한파쉼터 미운영", "○○사업 시행에 따라 미운영". 어느 날이 쉬는 날인지까지는 읽지 않고 안전한 쪽을 택했습니다. 이미 들어온 쉼터는 "비고 다시 읽기"가 맞춥니다 |
| 쉬는 요일 읽기 (12/7) | "월요일 휴관", "공휴일 휴무", "주말 휴관"처럼 쉬는 날이 적혀 있으면 통째로 빼지 않고 **그 날만 닫힌 것**으로 봅니다(그 날 추천에서 "지금 닫힘"으로 제외). 요일 없이 "미운영"이라고만 적힌 곳은 전처럼 통째로 뺍니다. 요일은 시간표 근거 앞에 `[쉬는 날 월]`로 적어 두고 읽습니다 — DDL 의 요일 구분이 평일/토/일/공휴일뿐이라 월요일을 따로 담을 칸이 없어서입니다. DDL 변경 없음 |
| 휴관·미운영 쉼터 골라 보기 (12/7) | 관리자 쉼터 탭에 "휴관·미운영 적힌 곳만" 거르기. 줄마다 "쉬는 날 월" / "통째로 쉼"을 보여 줍니다. `GET /shelters` · `/shelters/count` 에 `closure=true` 추가 |
| LLM② 호출 간격 (12/7 · 이슈 #3) | 12/7 새벽의 429 는 하루 한도가 아니라 **1분당 호출 수 한도**였습니다(같은 날 오전·오후 호출은 성공). LLM② 호출 사이에 4.5초를 둡니다(`remark-gap-ms`). 같은 문장을 다시 묻지 않게 된 뒤라 실제 호출은 몇 번뿐입니다 |
| 보호자 안내 진행 표시 (12/7 · 이슈 #2) | 부모님이 링크를 열지 않은 채 2차 알림·종료로 넘어간 안내는 가운데 회색 점 대신 **"부모님이 링크를 열지 않으심"**(주황)으로 적고, 일어난 순서대로 보여 줍니다 |
| 발송 관리 거르기 (12/7 · 이슈 #1) | 날짜와 받는 사람(부모님 문자 / 보호자 알림)으로 거를 수 있습니다. `GET /notifications` 에 `date` · `recipientType` 을 **추가**했고 기존 호출은 그대로입니다. 화면 위에 "안내 한 건에서 부모님 문자 1건 + 보호자마다 알림 1건이 나간다"는 설명을 둡니다 |
| 카카오맵 (12/6) | 지도 세 곳(부모님 링크 화면 · 보호자 화면 · 관리자 쉼터 지도)을 카카오맵으로. 카카오에 등록하지 않은 주소에서 열리면 저절로 전의 Leaflet + OpenStreetMap 으로 그립니다 (`common.js` 의 `openMap`). 관리자 지도는 초록(바로 추천) · 주황(조건부 안내) · 회색(안내 안 함) 세 가지 |
| 걸어서 몇 분 · 길찾기 (12/6) | 추천 쉼터마다 "걸어서 약 N분"(직선거리 × 1.3 ÷ 분속 48m 어림값)과 **길찾기 (카카오맵)** 버튼. 길찾기는 도착지만 넘기고 출발지는 카카오맵이 휴대폰의 현재 위치로 잡습니다 |
| 실제 길 기준 도보 시간 (12/6) | 카카오 **도보 경로 조회** API 로 추천 쉼터까지 길 거리와 시간을 받습니다. 카카오 시간과 어르신 걸음(분속 48m) 시간 가운데 **더 긴 쪽**을 보여 줍니다. 키(`.env` 의 `KAKAO_REST_KEY`)가 없거나 실패 · 하루 한도(900건)를 넘으면 직선거리 어림값으로 대체. 응답의 후보에 `walkDistanceM` · `walkMinutes` 추가 (`client/KakaoRouteClient` · `service/WalkRouteService`) |
| 보호자 알림의 거리 (12/6) | 보호자 알림 문장의 "약 302m"(직선)를, 길 기준 값을 받았을 때는 "걸어서 약 10분(길 따라 448m)"로 적습니다. 기본 문장 · LLM 에 주는 사실 · 받은 문장 검사가 모두 같은 값을 씁니다 (`MessageService.withWalk`). 못 받으면 전과 같이 직선거리 |
| 빌드 점검 | 올릴 때마다 GitHub Actions 가 빈 MySQL 에 서버를 실제로 띄우고 점검 프로그램(`checker/SumteoCheck.java`)을 돌립니다. 하나라도 실패하면 이미지를 만들지 않아 NAS 로 가지 않습니다 |
| DB · 기존 API | DDL 과 기존 API 주소는 바꾸지 않았습니다. 응답에 값이 늘어난 곳은 사용자 목록 · 발송 목록입니다 |

### 하지 못한 것 (그대로 적습니다)

- **실제 문자(SMS) 발송**: 모의 발송입니다. 부모님께 가는 문자는 발송 기록과 화면으로 확인합니다.
- **보호자 알림 실발송**(FCM · 메일): 코드는 있지만 실제로 보내 보지 못해 MOCK 으로 둡니다.
- **특일(공휴일) API**: 호출이 실패하는 원인을 찾지 못했습니다. 실패하면 설정 파일의 공휴일 목록만으로 판단합니다.
- 교수님 코드 중 페이징 · `BaseEntity` 류는 제출한 DDL · API 명세서를 바꾸지 않으려고 넣지 않았습니다 (8번 표).
