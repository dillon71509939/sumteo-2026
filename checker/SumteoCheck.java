import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 숨터 API 점검 프로그램 (수업의 ApiCheck 와 같은 방식).
 * 서버(localhost:8080)를 켠 상태에서 프로젝트 폴더에서 실행합니다. DB 는 01_schema → 02_seed 를 넣은 상태여야 합니다.
 *
 *   java checker\SumteoCheck.java        → 1~5단계 전부
 *   java checker\SumteoCheck.java 4      → 4단계만
 *   java checker\SumteoCheck.java 6      → 6단계(2차 알림, 1~2분 기다림) — 따로 실행
 *
 *   1단계 인증 · 회원          AuthController · UserController · jwt 패키지 · SecurityConfig
 *   2단계 부모님 · 보호자 연결   ElderController · CareLinkController
 *   3단계 수집 · 쉼터           SourceController · ShelterController · 소켓 수신
 *   4단계 특보 → 안내 → 추천 → 발송 → 링크 열람 → 격상 → 해제
 *   5단계 관리자
 *   6단계 30분 미열람 2차 알림  (환경변수 SUMTEO_GUIDANCE_ESCALATE_MINUTES=1 로 서버를 켰을 때만)
 *
 * 여러 번 돌려도 됩니다. 돌릴 때마다 새 보호자·새 부모님을 만들어 씁니다. 처음 상태로 돌리려면 01 → 02 SQL 을 다시 실행합니다.
 */
public class SumteoCheck {

    static final String BASE = "http://localhost:8080";
    static final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    static final String TAG = String.format("%06d", System.currentTimeMillis() % 1000000);
    static int ok = 0, fail = 0;
    static String hint = "";

    static String adminToken, daughterToken;   // 02_seed.sql 의 계정
    static String g1Token, g2Token;            // 이번 실행에서 새로 만드는 보호자 2명
    static long elderId = -1, careLink2Id = -1;
    static final String ELDER_PHONE = "010-" + TAG.substring(0, 2) + "00-" + TAG.substring(2);
    static final long NAMDONG = 4, BUPYEONG = 5, INCHEON = 1;   // 02_seed.sql 의 region_id

    record Res(int status, String body) {}

    public static void main(String[] args) throws Exception {
        int only = args.length > 0 ? Integer.parseInt(args[0]) : 0;
        if (!serverUp()) {
            System.out.println("[X] 서버에 연결할 수 없습니다: " + BASE);
            System.out.println("    → IntelliJ 에서 SumteoApiApplication 을 실행했는지 확인하세요.");
            return;
        }
        stage1(only == 0 || only == 1);   // 토큰과 새 보호자는 다른 단계에서도 쓰므로 항상 만든다
        if (adminToken == null || g1Token == null) {
            System.out.println("\n로그인이 되지 않아 나머지 단계를 건너뜁니다. (DB 기본 데이터 02_seed.sql 을 넣었는지 확인)");
        } else {
            stage2(only == 0 || only == 2);   // 부모님도 다른 단계에서 쓰므로 항상 만든다
            if (only == 0 || only == 3) stage3();
            if (only == 0 || only == 4) stage4();
            if (only == 0 || only == 5) stage5();
            if (only == 6) stage6();
        }
        System.out.println();
        System.out.println("결과: 통과 " + ok + " · 실패 " + fail);
    }

    // ---------------- 1단계: 인증 · 회원 ----------------
    static void stage1(boolean print) throws Exception {
        if (print) title(1, "인증 · 회원  /auth · /users", "AuthController · AuthService · UserService · jwt 패키지 · SecurityConfig");
        Res a = call("POST", "/auth/login", null, login("admin", "admin1234"));
        Res d = call("POST", "/auth/login", null, login("daughter", "guardian1234"));
        adminToken = text(a, "accessToken").orElse(null);
        daughterToken = text(d, "accessToken").orElse(null);
        Res s1 = call("POST", "/users", null, signup("g1_" + TAG, "점검보호자가"));
        Res s2 = call("POST", "/users", null, signup("g2_" + TAG, "점검보호자나"));
        Res l1 = call("POST", "/auth/login", null, login("g1_" + TAG, "Check1234!"));
        g1Token = text(l1, "accessToken").orElse(null);
        g2Token = text(call("POST", "/auth/login", null, login("g2_" + TAG, "Check1234!")), "accessToken").orElse(null);
        if (!print) return;

        expect(a, 200, "\"role\":\"ADMIN\"", "관리자 로그인");
        expect(d, 200, "accessToken", "보호자(daughter) 로그인");
        expect(call("POST", "/auth/login", null, login("daughter", "wrong-pass")), 400, "FAILURE_LOGIN", "틀린 비밀번호 → 400");
        expect(call("POST", "/auth/login", null, login("nobody_" + TAG, "guardian1234")), 400, "FAILURE_LOGIN", "없는 아이디도 같은 오류 (가입 여부를 알려 주지 않음)");
        expect(call("GET", "/users/me", daughterToken, null), 200, "\"roleCode\":\"GUARDIAN\"", "토큰으로 내 정보");
        expect(call("GET", "/users/me", null, null), 401, "FAILURE_JWT_VERIFIED", "토큰 없이 → 401");
        expect(call("GET", "/users/me", daughterToken + "x", null), 401, "INVALID_JWT", "변조된 토큰 → 401");
        String refresh = text(d, "refreshToken").orElse("");
        expect(call("GET", "/users/me", refresh, null), 401, "INVALID_JWT", "refresh 토큰으로는 API 를 부를 수 없음 → 401");
        expect(call("POST", "/auth/refresh", null, "{\"refreshToken\":\"" + refresh + "\"}"), 200, "accessToken", "refresh 토큰으로 access 토큰 재발급");
        expect(call("POST", "/auth/refresh", null, "{\"refreshToken\":\"" + daughterToken + "\"}"), 401, "INVALID_JWT", "access 토큰으로 재발급 시도 → 401");
        expect(call("POST", "/auth/logout", daughterToken, null), 200, "\"loggedOut\":true", "로그아웃");
        expect(s1, 200, "\"userId\":", "회원가입");
        expect(s2, 200, "\"userId\":", "회원가입 (두 번째 보호자)");
        expect(call("POST", "/users", null, signup("g1_" + TAG, "중복")), 409, "DUPLICATED_LOGIN_ID", "같은 아이디 → 409");
        expect(call("GET", "/users/check-id?userId=daughter", null, null), 200, "\"available\":false", "아이디 중복 확인: 이미 있는 아이디");
        expect(call("GET", "/users/check-id?userId=free_" + TAG, null, null), 200, "\"available\":true", "아이디 중복 확인: 쓸 수 있는 아이디");
        expect(call("POST", "/users", null, signup("g1x" + TAG, "점검보호자다")), 409, "DUPLICATED_PHONE", "이미 가입된 전화번호 → 409");
        expect(call("POST", "/users", null, "{\"userId\":\"p3_" + TAG + "\",\"pwd\":\"check1234\",\"displayName\":\"점검\",\"phone\":\"010-3" + TAG.substring(0, 3) + "-" + TAG.substring(3) + "3\"}"), 400, "대문자나 특수문자", "약한 비밀번호 → 400");
        expect(call("POST", "/users", null, "{\"userId\":\"p4_" + TAG + "\",\"pwd\":\"Check1234!\",\"displayName\":\"박성준asd\",\"phone\":\"010-4" + TAG.substring(0, 3) + "-" + TAG.substring(3) + "4\"}"), 400, "섞어 쓰거나", "한글·영문을 섞은 이름 → 400");
        expect(call("POST", "/users", null, "{\"userId\":\"ab\",\"pwd\":\"123\",\"displayName\":\"\"}"), 400, "INVALID_REQUEST", "짧은 아이디·비밀번호 → 400 (@Valid)");
        expect(l1, 200, "\"role\":\"GUARDIAN\"", "가입한 계정으로 로그인");
        expect(call("PUT", "/users/me/push-token", g1Token, "{\"pushToken\":\"device-token-" + TAG + "\"}"), 200, "\"saved\":true", "앱 알림 토큰 저장");
        expect(call("GET", "/users/me", g1Token, null), 200, "\"hasPushToken\":true", "저장한 토큰이 내 정보에 보임 (토큰 값은 내보내지 않음)");
        expect(call("GET", "/health", null, null), 200, "\"ok\":true", "서버 상태 (토큰 없이)");
        expect(call("GET", "/regions", g1Token, null), 200, "남동구", "지역 목록");
        expect(call("GET", "/nothing-here", g1Token, null), 404, "NOT_FOUND_ENDPOINT", "없는 주소 → 404");
    }

    // ---------------- 2단계: 부모님 · 보호자 연결 ----------------
    static void stage2(boolean print) throws Exception {
        if (print) title(2, "부모님 · 보호자 연결  /elders · /care-links", "ElderService · CareLinkService · domain/ElderProfile · CareLink");
        // 남동구청 근처에 사시는 부모님 (시드 쉼터들이 걸어서 갈 거리에 있다)
        Res created = call("POST", "/elders", g1Token, elder("어머니", ELDER_PHONE, NAMDONG, "37.4476", "126.7314", true));
        elderId = number(created, "elderId").orElse(-1L);
        // 두 번째 보호자: 연결 요청 → (승인 전 확인) → 관리자 승인. 4단계가 "보호자 2명"을 쓰므로 항상 만든다
        Res req = call("POST", "/care-links", g2Token, "{\"elderPhone\":\"" + ELDER_PHONE + "\",\"relationshipLabel\":\"자녀\"}");
        careLink2Id = number(req, "careLinkId").orElse(-1L);
        Res beforeApprove = call("GET", "/elders/" + elderId, g2Token, null);
        Res selfApprove = call("PUT", "/admin/care-links/" + careLink2Id + "/approve", g2Token, null);
        Res approved = call("PUT", "/admin/care-links/" + careLink2Id + "/approve", adminToken, null);
        if (!print) return;

        expect(created, 200, "\"careLinkId\":", "부모님 등록 (등록한 보호자는 바로 연결)");
        expect(call("POST", "/elders", g1Token, elder("어머니", "010-0000-0001", INCHEON, null, null, true)), 400, "INVALID_REGION", "지역이 군·구가 아님 → 400");
        expect(call("POST", "/elders", g1Token, elder("어머니", "010-0000-0002", NAMDONG, "37.44", null, true)), 400, "INVALID_COORDINATE", "위도만 있고 경도 없음 → 400");
        expect(call("POST", "/elders", g1Token, "{\"displayName\":\"\",\"phone\":\"\"}"), 400, "INVALID_REQUEST", "빈 값 → 400 (@Valid)");
        expect(call("POST", "/elders", g1Token, elder("어머니", "0107777", NAMDONG, null, null, true)), 400, "휴대전화 번호 형식", "휴대전화 모양이 아닌 번호 → 400 (문자를 보낼 수 없는 번호는 받지 않는다)");
        expect(call("POST", "/elders", g1Token, elder("앵망", "010-0000-0003", NAMDONG, null, null, true)), 400, "호칭은 목록에서", "목록에 없는 호칭 → 400");
        expect(call("GET", "/elders/" + elderId, g1Token, null), 200, "\"guardianCount\":2", "부모님 상세 (보호자 2명)");
        expect(call("GET", "/elders/" + elderId, daughterToken, null), 403, "FORBIDDEN_ACCESS", "연결되지 않은 보호자가 조회 → 403");
        expect(call("GET", "/elders/" + elderId, adminToken, null), 200, "어머니", "관리자는 조회 가능");
        expect(call("GET", "/elders/999999", adminToken, null), 404, "NOT_FOUND_ELDER", "없는 부모님 → 404");
        expect(call("PUT", "/elders/" + elderId, g1Token, elderUpdate("어머니", ELDER_PHONE, NAMDONG, "37.4476", "126.7314")), 200, "\"regionChanged\":false", "정보 수정 (지역 그대로)");
        expect(call("GET", "/care-links", g1Token, null), 200, "\"statusCode\":\"ACTIVE\"", "내 연결 목록");

        expect(req, 200, "WAITING_ADMIN", "추가 보호자 연결 요청 → 관리자 확인 대기");
        expect(beforeApprove, 403, "FORBIDDEN_ACCESS", "승인 전에는 조회 불가 → 403");
        expect(selfApprove, 403, "PERMISSION_DENIED", "보호자가 직접 승인 → 403");
        expect(approved, 200, "\"status\":\"ACTIVE\"", "관리자 승인");
        expect(call("GET", "/elders/" + elderId, g2Token, null), 200, "\"guardianCount\":2", "승인 뒤에는 조회 가능 · 보호자 2명");
        expect(call("POST", "/care-links", g2Token, "{\"elderPhone\":\"" + ELDER_PHONE + "\"}"), 409, "ALREADY_LINKED", "이미 연결됨 → 409");
        expect(call("POST", "/care-links", g2Token, "{\"elderPhone\":\"" + ELDER_PHONE.replace("-", "") + "\"}"), 409, "ALREADY_LINKED", "번호를 붙여 써도 같은 부모님을 찾음 (010-0000-0000 모양으로 맞춰 비교)");
        expect(call("POST", "/care-links", g2Token, "{\"elderPhone\":\"010-0000-9999\"}"), 404, "NOT_FOUND_ELDER", "없는 전화번호 → 404");
    }

    // ---------------- 3단계: 수집 · 쉼터 ----------------
    static void stage3() throws Exception {
        title(3, "수집 · 쉼터  /sources · /shelters", "SourceImportService · SourceRecordService · ShelterScheduleService · util/ParseUtil");
        String source = "CHECK_" + TAG;
        String csv = "쉼터명칭,도로명주소,위도,경도,수용인원(명),시설유형,평일운영시간,비고,담당자메모\\n"
                + "부평구청 민원실 " + TAG + ",인천광역시 부평구 부평대로 168,37.5074,126.7218,60명,관공서,9시~18시,폭염특보시 20시까지 연장,a\\n"
                + "부평 행복 경로당 " + TAG + ",인천광역시 부평구 경원대로 100,37.5080,126.7225,약 25,경로당,10:00-17:00,회원 이용,b\\n"
                + "좌표없는 쉼터 " + TAG + ",인천광역시 부평구 어딘가,,,10,도서관,9시~18시,,c\\n"
                + "칸이 모자란 줄 " + TAG + ",인천광역시\\n"
                + "대구 쉼터 " + TAG + ",대구광역시 서구 국채보상로 1,35.87,128.55,10,주민센터,9시~18시,,d\\n";
        String body = "{\"sourceName\":\"" + source + "\",\"datasetCode\":\"CHECK\",\"shelterType\":\"HEAT\",\"csv\":\"" + csv + "\"}";

        expect(call("POST", "/sources/import", g1Token, body), 403, "PERMISSION_DENIED", "보호자가 CSV 올리기 → 403");
        Res imported = call("POST", "/sources/import", adminToken, body);
        expect(imported, 200, "\"total\":5", "CSV 5줄 받음");
        expect(imported, 200, "\"ok\":2", "정상 2줄 (민원실 · 경로당)");
        expect(imported, 200, "\"rejected\":3", "격리 3줄 (좌표 없음 · 칸 수 · 인천 밖)");
        expect(imported, 200, "담당자메모", "표준 필드를 모르는 열은 쓰지 않고 알려 줌 (unmappedHeaders)");
        expect(call("POST", "/sources/import", adminToken, body), 200, "\"unchanged\":5", "같은 파일을 다시 올리면 전부 '이미 받음'");
        expect(call("POST", "/sources/import", adminToken, "{\"sourceName\":\"x\",\"datasetCode\":\"x\",\"shelterType\":\"HEAT\",\"csv\":\"열이름만\"}"), 400, "INVALID_CSV", "데이터 줄이 없는 CSV → 400");

        String batch = text(imported, "batchId").orElse("");
        Res rejected = call("GET", "/sources/records?status=REJECTED&batchId=" + batch, adminToken, null);
        expect(rejected, 200, "\"rejectReasonCode\":\"E11\"", "격리 사유 E11 (좌표 없음)");
        expect(rejected, 200, "\"rejectReasonCode\":\"E01\"", "격리 사유 E01 (칸 수가 다름)");
        expect(rejected, 200, "\"rejectReasonCode\":\"E40\"", "격리 사유 E40 (인천 밖)");
        expect(rejected, 200, "\"rejectField\":\"sido\"", "E40 의 사유 칸 = sido (시·도가 인천이 아님)");

        // 운영시간을 여러 모양으로 적은 줄 + 인천인데 군·구 이름이 없는 줄
        String csv2 = "시설명,주소,위도,경도,평일운영시간,비고\\n"
                + "띄어쓴 시간 " + TAG + ",인천광역시 부평구 부평대로 2,37.5071,126.7211,9시 30분 ~ 오후 6시,평소 18시까지 운영하며 폭염특보 시 21시까지 연장\\n"
                + "종일 운영 " + TAG + ",인천광역시 부평구 부평대로 3,37.5072,126.7212,00:00~24:00,\\n"
                + "휴관 적힌 곳 " + TAG + ",인천광역시 부평구 부평대로 4,37.5074,126.7214,9시~18시,마을사업 시행에 따라 미운영\\n"
                + "월요일 쉬는 곳 " + TAG + ",인천광역시 부평구 부평대로 5,37.5075,126.7215,9시~18시,*월요일 휴관으로 월요일은 쉼터 미운영\\n"
                + "군구 없는 주소 " + TAG + ",인천광역시 어딘가로 1,37.5073,126.7213,9시~18시,\\n";
        Res imported2 = call("POST", "/sources/import", adminToken, "{\"sourceName\":\"" + source + "\",\"datasetCode\":\"CHECK2\",\"shelterType\":\"HEAT\",\"csv\":\"" + csv2 + "\"}");
        expect(imported2, 200, "\"ok\":3", "운영시간을 다르게 적은 2줄 + 쉬는 요일이 적힌 1줄을 정상으로 읽음 (통째로 미운영인 줄은 확인필요)");
        expect(call("GET", "/sources/records?status=REJECTED&batchId=" + text(imported2, "batchId").orElse(""), adminToken, null), 200,
                "\"rejectField\":\"sigungu\"", "인천인데 군·구 이름이 없는 주소 → E40, 사유 칸 = sigungu");
        Res spaced = call("GET", "/shelters/" + number(call("GET", "/shelters?q=" + java.net.URLEncoder.encode("띄어쓴 시간 " + TAG, StandardCharsets.UTF_8), g1Token, null), "shelterId").orElse(-1L), g1Token, null);
        expect(spaced, 200, "\"opensAt\":\"09:30:00\"", "'9시 30분 ~ 오후 6시' → 09:30 시작");
        expect(spaced, 200, "\"closesAt\":\"18:00:00\"", "'오후 6시' → 18:00 마감");
        expect(spaced, 200, "\"extendedClosesAt\":\"21:00:00\"", "비고에 '18시까지 … 21시까지' → 더 늦은 21시가 연장 마감");
        Res allDay = call("GET", "/shelters/" + number(call("GET", "/shelters?q=" + java.net.URLEncoder.encode("종일 운영 " + TAG, StandardCharsets.UTF_8), g1Token, null), "shelterId").orElse(-1L), g1Token, null);
        expect(allDay, 200, "\"closesAt\":\"23:59:00\"", "'00:00~24:00' → 23:59 마감 (문자에는 '자정')");
        Res closure = call("GET", "/shelters/" + number(call("GET", "/shelters?q=" + java.net.URLEncoder.encode("휴관 적힌 곳 " + TAG, StandardCharsets.UTF_8), g1Token, null), "shelterId").orElse(-1L), g1Token, null);
        expect(closure, 200, "\"validationStatus\":\"REVIEW\"", "비고에 휴관·미운영이 적힌 쉼터 → 시간표를 읽었어도 '확인 필요' (바로 추천에서 빠짐)");
        check(closure.body().contains("비고에 휴관·미운영") && !closure.body().contains("\"validationStatus\":\"OK\""), "근거에 이유를 적고, 쓸 수 있는 시간표 줄은 남기지 않음");
        Res monday = call("GET", "/shelters/" + number(call("GET", "/shelters?q=" + java.net.URLEncoder.encode("월요일 쉬는 곳 " + TAG, StandardCharsets.UTF_8), g1Token, null), "shelterId").orElse(-1L), g1Token, null);
        check(monday.body().contains("[쉬는 날 월]") && monday.body().contains("\"validationStatus\":\"OK\""), "'월요일 휴관' → 시간표는 그대로 쓰고 쉬는 날만 표시 (월요일에만 닫힌 것으로 봄)");
        Res closureList = call("GET", "/shelters?closure=true&q=" + java.net.URLEncoder.encode(TAG, StandardCharsets.UTF_8), adminToken, null);
        check(closureList.body().contains("\"closureNote\":\"쉬는 날 월\"") && closureList.body().contains("통째로 쉼") && !closureList.body().contains("종일 운영"), "쉼터 목록을 '휴관·미운영 적힌 곳만'으로 거르고, 줄마다 내용을 붙임");
        expect(call("GET", "/shelters/count?closure=true&q=" + java.net.URLEncoder.encode(TAG, StandardCharsets.UTF_8), adminToken, null), 200, "\"total\":2", "거른 목록의 개수 = 2곳");

        String map = "{\"sourceName\":\"" + source + "\",\"datasetCode\":\"CHECK\",\"rawHeader\":\"담당자메모\",\"mappedField\":\"%s\"}";
        expect(call("POST", "/sources/header-map", adminToken, map.formatted("ignore")), 200, "\"mapped\":true", "열 이름을 관리자가 직접 연결");
        expect(call("POST", "/sources/header-map", adminToken, map.formatted("없는필드")), 400, "INVALID_STANDARD_FIELD", "표준 필드가 아닌 이름 → 400");
        expect(call("POST", "/sources/fetch", adminToken, "{\"dataset\":\"heat\"}"), 503, "PUBLIC_DATA_UNAVAILABLE", "공공 API 인증키 없음 → 503 (키를 넣었다면 이 줄은 실패해도 정상)");
        expect(call("GET", "/sources/fetch-status", adminToken, null), 200, "\"schedule\"", "쉼터 수집 현황 (자동 수집 시각 · 마지막 수집)");
        expect(call("GET", "/shelters?sort=region", adminToken, null), 200, "\"shelterId\"", "쉼터 목록: 지역순");
        expect(call("GET", "/shelters?sort=hours", adminToken, null), 200, "\"shelterId\"", "쉼터 목록: 운영시간 확인된 곳 먼저");
        expect(call("GET", "/shelters?sort=capacity&regionId=" + NAMDONG, adminToken, null), 200, "\"shelterId\"", "쉼터 목록: 남동구만, 수용 인원 많은 순");
        expect(call("GET", "/shelters/points", adminToken, null), 200, "\"radiusM\":360", "지도용 쉼터 위치 + 추천 반경");

        Res list = call("GET", "/shelters?q=" + java.net.URLEncoder.encode("부평구청 민원실 " + TAG, StandardCharsets.UTF_8), g1Token, null);
        expect(list, 200, "\"eligibilityCode\":\"OPEN\"", "쉼터 목록 검색 · 관공서 = 누구나(OPEN)");
        long shelterId = number(list, "shelterId").orElse(-1L);
        Res elderly = call("GET", "/shelters?q=" + java.net.URLEncoder.encode("부평 행복 경로당 " + TAG, StandardCharsets.UTF_8), g1Token, null);
        expect(elderly, 200, "\"eligibilityCode\":\"MEMBER_ONLY\"", "경로당 = 회원제(MEMBER_ONLY)");
        Res detail = call("GET", "/shelters/" + shelterId, g1Token, null);
        expect(detail, 200, "\"opensAt\":\"09:00:00\"", "쉼터 상세: '9시~18시' 를 시각으로 읽음");
        expect(detail, 200, "\"extendedClosesAt\":\"20:00:00\"", "비고 '폭염특보시 20시까지 연장' 을 규칙으로 읽음 (F4)");
        expect(detail, 200, "\"capacity\":60", "'60명' → 60");
        expect(call("GET", "/shelters/999999", g1Token, null), 404, "NOT_FOUND_SHELTER", "없는 쉼터 → 404");
        expect(call("POST", "/shelters/" + shelterId + "/schedule/parse", adminToken, "{\"remark\":\"폭염특보시 22시 30분까지 연장\"}"), 200, "\"extendedClosesAt\":\"22:30:00\"", "비고 해석 다시 실행 → 22시 30분");
        // 이슈 #3: 요일을 나눠 적은 비고는 요일마다 다른 연장 시각으로 저장한다 (평일 21시, 주말·공휴일 18시)
        expect(call("POST", "/shelters/" + shelterId + "/schedule/parse", adminToken, "{\"remark\":\"폭염특보 발효 시 (평일) 09~21, (주말, 공휴일) 10~18 운영 실시\"}"), 200, "\"extendedClosesAt\":\"21:00:00\"", "요일을 나눠 적은 비고를 규칙으로 읽음 (LLM 을 부르지 않음)");
        Res byDay = call("GET", "/shelters/" + shelterId, g1Token, null);
        check(byDay.body().contains("\"extendedClosesAt\":\"21:00:00\"") && byDay.body().contains("\"extendedClosesAt\":\"18:00:00\""), "연장 시각이 평일 21시 · 주말 18시로 따로 저장됨");
        check(byDay.body().split("\"extendedClosesAt\":\"18:00:00\"", -1).length - 1 == 3, "주말·공휴일 = 토 · 일 · 공휴일 3줄");
        // 실제 수집 원문의 꼴: 요일 말과 시각 사이에 다른 말이 끼어 있고, 24시까지라고 적혀 있다
        expect(call("POST", "/shelters/" + shelterId + "/schedule/parse", adminToken, "{\"remark\":\"폭염특보·열대야주의 발효 시, 평일에는 야간(18시~24시) 연장운영, 주말·공휴일에 개방(10시~22시) 운영\"}"), 200, "\"origin\":\"RULE\"", "'평일에는 야간(18시~24시)' 꼴도 규칙으로 읽음");
        Res gap = call("GET", "/shelters/" + shelterId, g1Token, null);
        check(gap.body().contains("\"extendedClosesAt\":\"23:59:00\"") && gap.body().contains("\"extendedClosesAt\":\"22:00:00\""), "24시 = 23:59 로, 평일과 주말·공휴일을 따로 저장");
        expect(call("POST", "/shelters/" + shelterId + "/schedule/parse", adminToken, "{\"remark\":\"평시, 한파 특보 발효 시 평일 기준 10:00 ~ 18:00 운영\"}"), 200, "\"extendedClosesAt\":\"18:00:00\"", "'평일 기준 10:00 ~ 18:00' 꼴도 규칙으로 읽음");
        expect(call("POST", "/shelters/" + shelterId + "/schedule/parse", adminToken, "{\"remark\":\"폭염특보시 22시 30분까지 연장\"}"), 200, "\"extendedClosesAt\":\"22:30:00\"", "요일을 말하지 않은 비고 → 모든 요일에 같은 시각");
        expect(call("POST", "/shelters/" + shelterId + "/schedule/parse", g1Token, "{\"remark\":\"x\"}"), 403, "PERMISSION_DENIED", "보호자가 비고 해석 → 403");
        // 비고 전체 다시 읽기: 위에서 22시 30분으로 바꿔 둔 쉼터가 원문 비고(20시)대로 돌아온다. LLM 은 부르지 않는다
        Res refreshed = call("POST", "/shelters/schedule/refresh", adminToken, null);
        expect(refreshed, 200, "\"byRule\":", "비고 전체 다시 읽기 (규칙으로 읽히는 문장은 횟수 제한 없이)");
        check(!refreshed.body().contains("\"byRule\":0"), "원문과 달라진 쉼터를 규칙으로 고침");
        expect(call("GET", "/shelters/" + shelterId, g1Token, null), 200, "\"extendedClosesAt\":\"20:00:00\"", "다시 읽은 뒤 원문 비고의 20시로 돌아옴");
        expect(call("POST", "/shelters/schedule/refresh", adminToken, null), 200, "\"byRule\":0", "한 번 더 돌리면 고칠 것이 없음 (같으면 건드리지 않음)");
        expect(call("POST", "/shelters/schedule/refresh", g1Token, null), 403, "PERMISSION_DENIED", "보호자가 비고 다시 읽기 → 403");

        // 소켓 수신 (9090 포트). 서버 설정에서 꺼 두었으면 건너뛴다
        try (Socket socket = new Socket("localhost", 9090)) {
            socket.setSoTimeout(15000);
            Writer out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
            out.write("#source=SOCKET_" + TAG + " dataset=CHECK type=COLD\n");
            out.write("시설명,주소,위도,경도,운영시간\n");
            out.write("소켓 한파쉼터 " + TAG + ",인천광역시 부평구 부평대로 1,37.5070,126.7210,9시~18시\n#END\n");
            out.flush();
            String reply = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
            check(reply != null && reply.contains("SUCCESS") && reply.contains("\"ok\":1"), "소켓(9090)으로 보낸 CSV 도 같은 길로 수집됨" + (reply == null ? "" : "  " + shorten(reply)));
        } catch (java.net.ConnectException e) {
            System.out.println("  [-]  소켓 수신이 꺼져 있어 건너뜀 (sumteo.ingest.socket-port)");
        }
    }

    // ---------------- 4단계: 특보 → 안내 → 추천 → 발송 → 열람 → 격상 → 해제 ----------------
    static void stage4() throws Exception {
        title(4, "특보 → 안내 → 추천 → 발송 → 링크 열람 → 격상 → 해제", "GuidanceFlowService · RiskEventService · GuidanceCaseService · RecommendationService · MessageService · NotificationService");
        // 이전 실행이 남긴 발효 중 특보를 정리한다 (없으면 409 — 괜찮다)
        for (String type : new String[]{"HEAT", "COLD", "PM"}) {
            call("POST", "/risk-events", adminToken, risk(NAMDONG, type, null, "LIFTED"));
            call("POST", "/risk-events", adminToken, risk(INCHEON, type, null, "LIFTED"));
        }

        expect(call("POST", "/risk-events", g1Token, risk(NAMDONG, "HEAT", "ADVISORY", "ISSUED")), 403, "PERMISSION_DENIED", "보호자가 특보 넣기 → 403");
        expect(call("POST", "/risk-events", adminToken, risk(NAMDONG, "HEAT", "BAD", "ISSUED")), 400, "INVALID_SEVERITY", "폭염에 '나쁨' 단계 → 400");
        expect(call("POST", "/risk-events", adminToken, risk(999999, "HEAT", "ADVISORY", "ISSUED")), 404, "NOT_FOUND_REGION", "없는 지역 → 404");
        expect(call("POST", "/risk-events", adminToken, risk(NAMDONG, "HEAT", null, "LIFTED")), 409, "RISK_NOT_ACTIVE", "발효 중인 특보가 없는데 해제 → 409");

        // ── 발효 ──
        Res issued = call("POST", "/risk-events", adminToken, risk(NAMDONG, "HEAT", "ADVISORY", "ISSUED"));
        expect(issued, 200, "\"action\":\"ISSUED\"", "남동구 폭염 주의보 발효 → 새 특보");
        expect(call("POST", "/risk-events", adminToken, risk(NAMDONG, "HEAT", "ADVISORY", "ISSUED")), 200, "\"action\":\"DUPLICATE\"", "같은 특보를 또 받음 → 아무것도 하지 않음");
        expect(call("GET", "/risk-events", g1Token, null), 200, "\"riskType\":\"HEAT\"", "발효 중인 특보 목록");

        long caseId = myLatestCase(g1Token);
        Res detail = call("GET", "/guidance-cases/" + caseId, g1Token, null);
        expect(detail, 200, "\"caseStatus\":\"SENT\"", "내 부모님에게 안내가 만들어지고 문자가 접수됨 (CREATED → SENT)");
        check(count(detail.body(), "\"recipientType\":\"ELDER\"") == 1 && count(detail.body(), "\"recipientType\":\"GUARDIAN\"") == 2,
                "받는 사람마다 발송 1건씩: 부모님 1 + 보호자 2");
        expect(detail, 200, "\"candidates\":[", "쉼터 추천 기록이 붙어 있음");
        expect(detail, 200, "MEMBER_ONLY", "빠진 쉼터도 이유와 함께 남음 (경로당 = 회원제)");
        expect(detail, 200, "TOO_FAR", "빠진 이유: 360m 밖");
        // 아래 세 줄은 "지금 열려 있는 쉼터"가 있어야 점검할 수 있다. 밤에는 환경변수 SUMTEO_DEMO_RECOMMEND_TIME=14:00 로 서버를 켠다
        int selected = count(detail.body(), "\"decisionCode\":\"SELECTED\"");
        boolean officeOpen = detail.body().contains("남동구청 민원실이 저녁 6시까지 열어요");   // 낮(9~18시)에만 참
        if (selected > 0) {
            check(selected <= 3, "추천은 가까운 순 3곳까지 (지금 " + selected + "곳)");
            expect(detail, 200, "까지 열어요", "부모님 문자에 쉼터 이름과 마감 시각이 들어 있음");
            expect(detail, 200, "댁에서 약", "자녀 알림에 가장 가까운 쉼터 · 거리 · 마감 시각이 들어 있음 (기획안 6-2 예시)");
        } else {
            System.out.println("  [-]  지금은 열린 쉼터가 없는 시각이라 추천 점검을 건너뜀 → SUMTEO_DEMO_RECOMMEND_TIME=14:00 로 서버를 켜면 점검됨");
        }
        expect(call("GET", "/guidance-cases/" + caseId, daughterToken, null), 403, "FORBIDDEN_ACCESS", "남의 부모님 안내 → 403");
        expect(call("POST", "/notifications/send", adminToken, "{\"caseId\":" + caseId + "}"), 200, "\"created\":0", "다시 보내기 → 이미 보낸 사람에게는 또 만들지 않음 (멱등키)");

        // ── 부모님이 문자 링크를 누름 ──
        Matcher m = Pattern.compile("/w/([A-Za-z0-9_\\-]+)").matcher(detail.body());
        String token = m.find() ? m.group(1) : "none";
        Res page = call("GET", "/w/" + token, null, null);
        check(page.status() == 200 && page.body().contains("<html"), "문자 링크를 열면 화면(HTML)이 나옴 — 로그인 없음");
        expect(call("GET", "/w/" + token + "/map", null, null), 200, "\"riskType\":\"HEAT\"", "화면이 부르는 안내 내용");
        expect(call("GET", "/guidance-cases/" + caseId, g1Token, null), 200, "\"caseStatus\":\"OPENED\"", "열람이 기록됨 (SENT → OPENED)");
        expect(call("POST", "/w/" + token + "/location", null, "{\"lat\":37.4460,\"lng\":126.7335,\"accuracyM\":15}"), 200, "\"shelters\":[", "현재 위치로 다시 찾기");
        expect(call("POST", "/w/" + token + "/location", null, "{\"lat\":10,\"lng\":10}"), 400, "INVALID_COORDINATE", "국내 범위 밖 좌표 → 400");
        expect(call("GET", "/w/no-such-token/map", null, null), 404, "NOT_FOUND_GUIDANCE_CASE", "없는 링크 → 404");

        // ── 격상 ──
        expect(call("POST", "/risk-events", adminToken, risk(NAMDONG, "HEAT", "WARNING", "ISSUED")), 200, "\"action\":\"UPGRADED\"", "경보로 격상");
        Res upgraded = call("GET", "/guidance-cases/" + caseId, g1Token, null);
        expect(upgraded, 200, "\"riskRevision\":2", "새 안내를 만들지 않고 같은 안내를 버전 2 로 다시 평가");
        expect(upgraded, 200, "\"caseStatus\":\"SENT\"", "새 문자가 접수돼 다시 SENT (30분을 처음부터 다시 잼)");
        check(count(upgraded.body(), "\"eventRevision\":2,\"createdAt\"") == 3, "버전 2 의 알림이 3명에게 새로 나감 (이전 이력은 그대로)");
        if (officeOpen) {
            expect(upgraded, 200, "남동구청 민원실이 밤 9시까지 열어요", "경보라서 '특보 시 연장' 시각(저녁 6시 → 밤 9시)이 문자에 반영됨");
        }
        check(call("GET", "/w/" + token + "/map", null, null).status() == 200, "먼저 받은 문자의 링크가 격상 뒤에도 그대로 열림");
        expect(call("POST", "/risk-events", adminToken, risk(NAMDONG, "HEAT", "ADVISORY", "ISSUED")), 200, "\"action\":\"DUPLICATE\"", "더 낮은 단계가 다시 옴 → 무시");

        // ── 추천 미리보기 · 안내문 미리보기 · 발송 조회 ──
        Res preview = call("POST", "/recommendations", g1Token, "{\"elderId\":" + elderId + ",\"riskType\":\"HEAT\"}");
        expect(preview, 200, "\"candidates\":[", "앱의 '지금 추천 미리보기'");
        long runId = number(preview, "runId").orElse(-1L);
        expect(call("GET", "/recommendations/" + runId, g1Token, null), 200, "\"locationSource\":\"REGISTERED\"", "추천 기록 조회");
        expect(call("GET", "/recommendations/" + runId, daughterToken, null), 403, "FORBIDDEN_ACCESS", "남의 추천 기록 → 403");
        expect(call("POST", "/recommendations", g1Token, "{\"elderId\":" + elderId + ",\"riskType\":\"PM\"}"), 400, "NO_SHELTER_FOR_RISK_TYPE", "미세먼지는 쉼터 추천 없음 → 400");
        expect(call("GET", "/recommendations/coverage?elderId=" + elderId, g1Token, null), 200, "\"heat\":{\"direct\":", "댁 근처 안내 가능 쉼터 (평소 확인용: 바로 · 조건부 · 가장 가까운 곳)");
        // 경로당 옆 → 바로 추천할 곳이 없는 때에는 조건부 안내가 나온다
        Res nearElderly = call("POST", "/recommendations", g1Token, "{\"elderId\":" + elderId + ",\"riskType\":\"HEAT\",\"lat\":37.5080,\"lng\":126.7225}");
        expect(nearElderly, 200, "\"runId\"", "경로당 옆에서 추천 미리보기");
        // 요일 · 시각에 따라 근처 공개 쉼터가 열려 있으면 조건부 안내가 나오지 않는다 (평일 낮에는 공개 쉼터가 먼저 추천된다)
        if (nearElderly.body().contains("\"conditional\":true")) {
            expect(nearElderly, 200, "\"memberOnly\":", "바로 추천할 곳이 없으면 조건부로 안내 (conditional · memberOnly)");
        } else {
            System.out.println("  [-]  지금은 공개 쉼터가 열려 있거나 경로당이 닫힌 때라 조건부 안내 점검을 건너뜀");
        }
        expect(call("POST", "/messages/compose", adminToken, "{\"caseId\":" + caseId + ",\"audience\":\"ELDER\",\"type\":\"FIRST\"}"), 200, "[숨터]", "안내문 미리보기");
        expect(call("POST", "/messages/compose", g1Token, "{\"caseId\":" + caseId + "}"), 403, "PERMISSION_DENIED", "보호자가 안내문 미리보기 → 403");
        Res sent = call("GET", "/notifications?caseId=" + caseId, g1Token, null);
        expect(sent, 200, "\"attemptNo\":1", "발송 목록에 시도 이력이 붙어 있음");
        long notificationId = number(sent, "notificationId").orElse(-1L);
        expect(call("POST", "/notifications/" + notificationId + "/retry", adminToken, null), 409, "NOT_RETRYABLE", "성공한 발송을 재시도 → 409 (실패한 것만 가능)");
        expect(call("POST", "/notifications/999999/retry", adminToken, null), 404, "NOT_FOUND_NOTIFICATION", "없는 발송 → 404");

        // ── 해제 ──
        expect(call("POST", "/risk-events", adminToken, risk(NAMDONG, "HEAT", null, "LIFTED")), 200, "\"action\":\"LIFTED\"", "특보 해제");
        Res lifted = call("GET", "/guidance-cases/" + caseId, g1Token, null);
        expect(lifted, 200, "\"closeReason\":\"LIFTED\"", "안내 종료 (사유: 해제)");
        check(count(lifted.body(), "\"notificationType\":\"LIFTED\"") == 3, "해제 안내가 3명에게 나감");
        expect(call("POST", "/w/" + token + "/location", null, "{\"lat\":37.4460,\"lng\":126.7335}"), 409, "GUIDANCE_CLOSED", "종료된 안내에서 위치 재조회 → 409");

        // ── 같은 날 다시 발효 → 새 특보 · 새 안내 ──
        Res again = call("POST", "/risk-events", adminToken, risk(NAMDONG, "HEAT", "ADVISORY", "ISSUED"));
        expect(again, 200, "\"action\":\"ISSUED\"", "해제 뒤 같은 날 다시 발효 → 새 특보로 받음");
        long case2 = myLatestCase(g1Token);
        check(case2 != caseId && case2 > 0, "새 안내가 만들어짐");
        // 동의 철회 → 종료 (사유: 동의 철회)
        expect(call("PUT", "/elders/" + elderId + "/consent", g1Token, "{\"consentSms\":false}"), 200, "\"consentSms\":false", "문자 동의 철회");
        expect(call("GET", "/guidance-cases/" + case2, g1Token, null), 200, "\"closeReason\":\"CONSENT_REVOKED\"", "진행 중이던 안내 종료 (사유: 동의 철회)");
        call("PUT", "/elders/" + elderId + "/consent", g1Token, "{\"consentSms\":true}");

        // ── 미세먼지: 쉼터 없이 주의 안내만 ──
        expect(call("POST", "/risk-events", adminToken, risk(NAMDONG, "PM", "BAD", "ISSUED")), 200, "\"action\":\"ISSUED\"", "미세먼지 '나쁨' 발효");
        long case3 = myLatestCase(g1Token);
        Res pm = call("GET", "/guidance-cases/" + case3, g1Token, null);
        expect(pm, 200, "\"mode\":\"CAUTION\"", "미세먼지 안내는 주의 안내(CAUTION)");
        expect(pm, 200, "\"recommendation\":null", "쉼터 추천을 돌리지 않음");
        expect(pm, 200, "마스크", "행동요령 문장이 문자에 들어 있음");
        // 지역 변경 → 종료 (사유: 지역 변경)
        expect(call("PUT", "/elders/" + elderId, g1Token, elderUpdate("어머니", ELDER_PHONE, BUPYEONG, "37.5074", "126.7218")), 200, "\"regionChanged\":true", "사시는 곳을 부평구로 변경");
        expect(call("GET", "/guidance-cases/" + case3, g1Token, null), 200, "\"closeReason\":\"REGION_CHANGED\"", "진행 중이던 안내 종료 (사유: 지역 변경)");

        // ── 시 단위 특보: 인천광역시 특보가 하위 군·구(부평구)에 사는 부모님에게도 간다 ──
        expect(call("POST", "/risk-events", adminToken, risk(INCHEON, "COLD", "ADVISORY", "ISSUED")), 200, "\"action\":\"ISSUED\"", "인천광역시 한파 주의보 발효");
        long case4 = myLatestCase(g1Token);
        Res cold = call("GET", "/guidance-cases/" + case4, g1Token, null);
        check(case4 != case3 && cold.body().contains("\"riskType\":\"COLD\"") && cold.body().contains("\"regionName\":\"인천광역시\""),
                "시 단위 특보가 부평구에 사는 부모님에게도 안내됨");

        // ── 보호자 연결 해제 ──
        expect(call("DELETE", "/care-links/" + careLink2Id, g1Token, null), 403, "PERMISSION_DENIED", "남의 연결을 해제 → 403");
        expect(call("DELETE", "/care-links/" + careLink2Id, g2Token, null), 200, "\"status\":\"RELEASED\"", "두 번째 보호자 연결 해제");
        expect(call("GET", "/elders/" + elderId, g2Token, null), 403, "FORBIDDEN_ACCESS", "해제 뒤에는 조회 불가 → 403");

        // ── 같은 특보가 동시에 두 번 들어와도 한 번만 등록된다 (지역 행 잠금) ──
        final long YEONSU = 3;
        boolean onceEach = true;
        for (int round = 0; round < 3; round++) {
            var first = java.util.concurrent.CompletableFuture.supplyAsync(SumteoCheck::issuePmInYeonsu);
            var second = java.util.concurrent.CompletableFuture.supplyAsync(SumteoCheck::issuePmInYeonsu);
            String actions = first.get() + "+" + second.get();
            onceEach &= actions.equals("ISSUED+DUPLICATE") || actions.equals("DUPLICATE+ISSUED");
            call("POST", "/risk-events", adminToken, risk(YEONSU, "PM", null, "LIFTED"));
        }
        check(onceEach, "같은 특보를 동시에 두 번 넣어도 한 번만 ISSUED, 다른 하나는 DUPLICATE (3번 반복)");

        // 정리: 남겨 둔 특보 해제, 부모님을 남동구로 되돌림
        for (String[] r : new String[][]{{"" + NAMDONG, "HEAT"}, {"" + NAMDONG, "PM"}, {"" + INCHEON, "COLD"}}) {
            call("POST", "/risk-events", adminToken, risk(Long.parseLong(r[0]), r[1], null, "LIFTED"));
        }
        call("PUT", "/elders/" + elderId, g1Token, elderUpdate("어머니", ELDER_PHONE, NAMDONG, "37.4476", "126.7314"));
    }

    // ---------------- 5단계: 관리자 ----------------
    static void stage5() throws Exception {
        title(5, "관리자  /admin", "AdminService · AdminController · SecurityConfig(/admin/** = ADMIN)");
        Res dash = call("GET", "/admin/dashboard", adminToken, null);
        expect(dash, 200, "\"openRatePct\":", "대시보드: 열람률");
        expect(dash, 200, "\"successRatePct\":", "대시보드: 발송 성공률");
        expect(dash, 200, "\"escalationCount\":", "대시보드: 2차 알림 건수");
        expect(dash, 200, "\"recentCases\":[", "대시보드: 최근 안내");
        expect(dash, 200, "\"rejectReasonCode\":\"E", "대시보드: 격리 사유별 건수 (F13)");
        expect(call("GET", "/admin/dashboard", g1Token, null), 403, "PERMISSION_DENIED", "보호자가 대시보드 → 403");
        expect(call("GET", "/admin/llm-executions?failedOnly=true", adminToken, null), 200, "\"data\":[", "LLM 기록 조회 (LLM 을 안 켰으면 빈 목록)");
        expect(call("PUT", "/admin/llm-executions/999999/review", adminToken, "{\"approve\":true}"), 404, "NOT_FOUND_LLM_EXECUTION", "없는 LLM 기록 검토 → 404");
        expect(call("GET", "/notifications", adminToken, null), 200, "\"recipientName\"", "발송 목록에 받는 사람 설명(이름 · 가린 번호 · 가족)");
        expect(call("GET", "/admin/users?q=1111", adminToken, null), 200, "010-****-2222", "사용자 검색: 전화번호 숫자로 찾고, 목록에는 가린 번호");
        expect(call("GET", "/sources/records?status=OK&limit=3", adminToken, null), 200, "\"counts\":[", "원문 기록과 상태별 건수");
        expect(call("GET", "/sources/records?limit=1&page=2", adminToken, null), 200, "\"page\":2", "원문 기록 쪽 넘김 (page · size · total)");
        // 계정 삭제: 새 보호자를 만들고 → 부모님 등록 · 추천 한 번(딸린 기록 만들기) → 관리자가 삭제 → 부모님도 함께 지워짐
        Res s3 = call("POST", "/users", null, signup("g3_" + TAG, "점검보호자라"));
        long g3 = number(s3, "userId").orElse(-1L);
        String g3Token = text(call("POST", "/auth/login", null, login("g3_" + TAG, "Check1234!")), "accessToken").orElse(null);
        long g3Elder = number(call("POST", "/elders", g3Token, elder("아버지", "010-" + TAG.substring(0, 2) + "33-" + TAG.substring(2), NAMDONG, "37.4476", "126.7314", true)), "elderId").orElse(-1L);
        call("POST", "/recommendations", g3Token, "{\"elderId\":" + g3Elder + ",\"riskType\":\"HEAT\"}");
        expect(call("GET", "/admin/users/" + g3, adminToken, null), 200, "\"otherGuardians\":0", "사용자 상세에 부모님 정보 (가린 번호 · 동의 · 다른 보호자 수)");
        expect(call("DELETE", "/admin/users/1", adminToken, null), 409, "CANNOT_DELETE_USER", "관리자 계정 · 내 계정은 지울 수 없음 → 409");
        expect(call("DELETE", "/admin/users/" + g3, g1Token, null), 403, "PERMISSION_DENIED", "보호자가 계정 삭제 → 403");
        expect(call("DELETE", "/admin/users/" + g3, adminToken, null), 200, "\"deletedElders\":1", "계정 삭제: 이 보호자만 모시던 부모님과 기록도 함께");
        expect(call("GET", "/admin/users/" + g3, adminToken, null), 404, "NOT_FOUND_USER", "지운 계정은 없음 → 404");
        expect(call("POST", "/auth/login", null, login("g3_" + TAG, "Check1234!")), 400, "FAILURE_LOGIN", "지운 계정으로 로그인 → 400");
        expect(call("GET", "/shelters/count", adminToken, null), 200, "\"total\":", "쉼터 수 (쪽 넘김용)");
        expect(call("GET", "/shelters?page=1", adminToken, null), 200, "\"shelterId\"", "쉼터 목록 한 쪽 (page)");
        expect(call("GET", "/guidance-cases", adminToken, null), 200, "\"caseId\":", "관리자는 전체 안내 목록");
        expect(call("GET", "/notifications?status=SENT", adminToken, null), 200, "\"statusCode\":\"SENT\"", "발송 목록을 상태로 거름");
        Res elderOnly = call("GET", "/notifications?recipientType=ELDER", adminToken, null);   // 이슈 #1
        check(elderOnly.status() == 200 && elderOnly.body().contains("\"recipientType\":\"ELDER\"") && !elderOnly.body().contains("\"recipientType\":\"GUARDIAN\""), "발송 목록을 받는 사람(부모님만)으로 거름");
        expect(call("GET", "/notifications?date=" + java.time.LocalDate.now(), adminToken, null), 200, "\"recipientName\"", "발송 목록을 날짜(오늘)로 거름");
        expect(call("GET", "/notifications?date=2000-01-01", adminToken, null), 200, "\"data\":[]", "발송이 없던 날짜 → 빈 목록");
    }

    // ---------------- 6단계: 30분 미열람 2차 알림 (따로 실행) ----------------
    static void stage6() throws Exception {
        title(6, "30분 미열람 → 보호자 2차 알림", "scheduler/GuidanceScheduler · GuidanceFlowService.escalateUnopened · GuidanceCaseService.escalate");
        System.out.println("  서버를 환경변수 SUMTEO_GUIDANCE_ESCALATE_MINUTES=1 로 켰을 때만 통과합니다 (기본 30분). 최대 150초 기다립니다…");
        call("POST", "/risk-events", adminToken, risk(NAMDONG, "HEAT", null, "LIFTED"));
        expect(call("POST", "/risk-events", adminToken, risk(NAMDONG, "HEAT", "ADVISORY", "ISSUED")), 200, "\"action\":\"ISSUED\"", "폭염 주의보 발효");
        long caseId = myLatestCase(g1Token);
        Res detail = call("GET", "/guidance-cases/" + caseId, g1Token, null);
        for (int i = 0; i < 30 && !detail.body().contains("\"caseStatus\":\"ESCALATED\""); i++) {
            Thread.sleep(5000);
            detail = call("GET", "/guidance-cases/" + caseId, g1Token, null);
        }
        expect(detail, 200, "\"caseStatus\":\"ESCALATED\"", "링크를 열지 않고 기다리면 SENT → ESCALATED");
        expect(detail, 200, "\"notificationType\":\"ESCALATION\"", "보호자에게 2차 알림이 나감");
        // 발송 한 건(중괄호 하나) 안에 ELDER 와 ESCALATION 이 같이 있으면 부모님에게 2차가 간 것이다
        boolean elderGotSecond = Pattern.compile("\\{[^{}]*\"recipientType\":\"ELDER\"[^{}]*\"notificationType\":\"ESCALATION\"[^{}]*\\}").matcher(detail.body()).find()
                || Pattern.compile("\\{[^{}]*\"notificationType\":\"ESCALATION\"[^{}]*\"recipientType\":\"ELDER\"[^{}]*\\}").matcher(detail.body()).find();
        check(!elderGotSecond, "2차 알림은 보호자에게만 (부모님에게는 다시 보내지 않음)");
        call("POST", "/risk-events", adminToken, risk(NAMDONG, "HEAT", null, "LIFTED"));
    }

    // ================= 공통 =================
    /** 내 부모님(elderId)의 가장 최근 안내 번호 */
    /** 연수구(3)에 미세먼지 '나쁨' 을 넣고 서버가 돌려준 action 을 돌려준다 (동시 요청 점검용) */
    static String issuePmInYeonsu() {
        try {
            return text(call("POST", "/risk-events", adminToken, risk(3, "PM", "BAD", "ISSUED")), "action").orElse("ERROR");
        } catch (Exception e) {
            return "ERROR";
        }
    }

    static long myLatestCase(String token) throws Exception {
        Res list = call("GET", "/guidance-cases", token, null);
        Matcher m = Pattern.compile("\"caseId\":(\\d+),\"elderId\":" + elderId + ",").matcher(list.body());
        return m.find() ? Long.parseLong(m.group(1)) : -1;   // 목록이 최근 순이라 처음 나온 것이 가장 최근
    }

    static Res call(String method, String path, String token, String json) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(BASE + path)).timeout(Duration.ofSeconds(20));
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (json == null) b.method(method, HttpRequest.BodyPublishers.noBody());
        else b.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(json));
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        return new Res(r.statusCode(), r.body());
    }

    static boolean serverUp() {
        try {
            http.send(HttpRequest.newBuilder(URI.create(BASE + "/v3/api-docs")).build(), HttpResponse.BodyHandlers.discarding());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static String login(String userId, String pwd) {
        return "{\"userId\":\"" + userId + "\",\"pwd\":\"" + pwd + "\"}";
    }

    static String signup(String userId, String name) {
        // 한 전화번호로는 계정 하나만 만들 수 있다 → 아이디(g1_… · g2_…)의 숫자와 실행 표식으로 번호를 달리한다
        String n = userId.substring(1, 2);
        String phone = "010-" + n + TAG.substring(0, 3) + "-" + TAG.substring(3) + n;
        return "{\"userId\":\"" + userId + "\",\"pwd\":\"Check1234!\",\"displayName\":\"" + name + "\",\"phone\":\"" + phone + "\"}";
    }

    static String elder(String name, String phone, long regionId, String lat, String lng, boolean consent) {
        return "{\"displayName\":\"" + name + "\",\"phone\":\"" + phone + "\",\"regionId\":" + regionId + ",\"lat\":" + lat + ",\"lng\":" + lng
                + ",\"consentSms\":" + consent + ",\"relationshipLabel\":\"자녀\"}";
    }

    static String elderUpdate(String name, String phone, long regionId, String lat, String lng) {
        return "{\"displayName\":\"" + name + "\",\"phone\":\"" + phone + "\",\"regionId\":" + regionId + ",\"lat\":" + lat + ",\"lng\":" + lng + "}";
    }

    static String risk(long regionId, String type, String severity, String action) {
        return "{\"regionId\":" + regionId + ",\"riskType\":\"" + type + "\",\"severity\":" + (severity == null ? "null" : "\"" + severity + "\"")
                + ",\"action\":\"" + action + "\"}";
    }

    static int count(String body, String piece) {
        int n = 0;
        for (int i = body.indexOf(piece); i >= 0; i = body.indexOf(piece, i + piece.length())) n++;
        return n;
    }

    static String shorten(String s) {
        return s.length() > 150 ? s.substring(0, 150) + "…" : s;
    }

    static Optional<Long> number(Res r, String key) {
        Matcher m = Pattern.compile("\"" + key + "\":(\\d+)").matcher(r.body());
        return (r.status() == 200 && m.find()) ? Optional.of(Long.parseLong(m.group(1))) : Optional.empty();
    }

    static Optional<String> text(Res r, String key) {
        Matcher m = Pattern.compile("\"" + key + "\":\"([^\"]+)\"").matcher(r.body());
        return (r.status() == 200 && m.find()) ? Optional.of(m.group(1)) : Optional.empty();
    }

    static void title(int n, String name, String where) {
        System.out.println();
        System.out.println("[" + n + "단계] " + name);
        hint = where;
    }

    static void expect(Res r, int status, String contains, String what) {
        if (r.status() == status && r.body().contains(contains)) {
            check(true, what);
            return;
        }
        check(false, what + "  |  기대 " + status + " (" + contains + "), 실제 " + r.status() + " " + shorten(r.body()));
        if (r.body().contains("NOT_FOUND_ENDPOINT")) {
            System.out.println("       → 이 주소를 받는 Controller 메서드가 없습니다 (@RequestMapping·@GetMapping 주소 확인)");
        } else if (r.status() == 500) {
            System.out.println("       → 서버 Run 창의 [UnhandledException] 빨간 줄을 보세요");
        } else if (r.status() == 403 && status != 403) {
            System.out.println("       → SecurityConfig 의 주소별 권한 규칙을 확인하세요");
        }
    }

    static void check(boolean pass, String msg) {
        if (pass) { ok++; System.out.println("  [OK] " + msg); }
        else { fail++; System.out.println("  [X]  " + msg); System.out.println("       → 볼 곳: " + hint); }
    }
}
