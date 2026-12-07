package kr.ac.kopo.sumteo.error;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 이 서비스의 모든 오류를 한 곳에 모은 목록.
 * 오류마다 HTTP 상태 코드와 화면에 보여 줄 문장(한국어·영어)을 정해 둔다.
 * 새 오류가 필요하면 여기에 한 줄 추가하고, Service 에서 throw new XxxException(ErrorCode.이름) 한다.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // ── 공통 ──
    INVALID_REQUEST(400, "요청 값이 올바르지 않습니다.", "Invalid request."),
    NOT_FOUND_ENDPOINT(404, "없는 주소입니다.", "Endpoint not found."),
    METHOD_NOT_ALLOWED(405, "허용되지 않은 메서드입니다.", "Method not allowed."),
    DATA_INTEGRITY_VIOLATION(409, "다른 데이터가 사용 중이거나 중복된 값입니다.", "Data integrity violation."),
    SERVER_ERROR(500, "서버 오류가 발생했습니다.", "Server error."),

    // ── 인증·권한 (JWT) ──
    FAILURE_LOGIN(400, "아이디 또는 비밀번호가 맞지 않습니다.", "Invalid login id or password."),
    DUPLICATED_LOGIN_ID(409, "이미 사용 중인 아이디입니다.", "Login id already exists."),
    DUPLICATED_PHONE(409, "이미 가입된 휴대전화 번호입니다.", "Phone number already registered."),
    NOT_FOUND_USER(404, "사용자를 찾을 수 없습니다.", "User not found."),
    CANNOT_DELETE_USER(409, "관리자 계정과 내 계정은 지울 수 없습니다.", "This account cannot be deleted."),
    USER_PROFILE_CHANGED(409, "다른 관리자가 정보를 수정했습니다. 상세를 다시 열어 최신 값을 확인해 주세요.", "The user profile has changed."),
    FAILURE_JWT_VERIFIED(401, "로그인이 필요합니다.", "Authentication required."),
    INVALID_JWT(401, "올바르지 않은 토큰입니다.", "Invalid token."),
    JWT_EXPIRED(401, "토큰이 만료되었습니다. 다시 로그인하세요.", "Token expired."),
    PERMISSION_DENIED(403, "권한이 없습니다.", "Permission denied."),
    FORBIDDEN_ACCESS(403, "연결되지 않은 부모님의 정보입니다.", "Forbidden access."),

    // ── 부모님 · 보호자 연결 · 지역 ──
    NOT_FOUND_ELDER(404, "부모님 정보를 찾을 수 없습니다.", "Elder not found."),
    NOT_FOUND_REGION(404, "지역을 찾을 수 없습니다.", "Region not found."),
    INVALID_REGION(400, "지역은 인천의 군·구 중 하나여야 합니다.", "Region must be a district of Incheon."),
    INVALID_COORDINATE(400, "좌표는 둘 다 없거나, 국내 범위의 한 쌍이어야 합니다.", "Invalid coordinate."),
    NOT_FOUND_CARE_LINK(404, "보호자 연결을 찾을 수 없습니다.", "Care link not found."),
    ALREADY_LINKED(409, "이미 연결되어 있습니다.", "Already linked."),
    DUPLICATED_ELDER_PHONE(409, "같은 전화번호의 부모님이 여러 명입니다. 관리자에게 문의하세요.", "Multiple elders share this phone number."),

    // ── 데이터 수집 · 쉼터 ──
    INVALID_CSV(400, "CSV 에 열 이름 줄과 데이터 줄이 필요합니다.", "CSV needs a header line and data lines."),
    INVALID_STANDARD_FIELD(400, "표준 필드 이름이 아닙니다.", "Not a standard field."),
    NOT_FOUND_SHELTER(404, "쉼터를 찾을 수 없습니다.", "Shelter not found."),
    NO_REMARK_TO_PARSE(400, "해석할 비고 문장이 없습니다.", "No remark to parse."),
    PUBLIC_DATA_UNAVAILABLE(503, "공공데이터를 불러오지 못했습니다.", "Public data is unavailable."),

    // ── 특보 ──
    INVALID_SEVERITY(400, "이 위험 종류에 쓸 수 없는 단계입니다.", "Severity does not match the risk type."),
    NOT_FOUND_RISK_EVENT(404, "특보를 찾을 수 없습니다.", "Risk event not found."),
    RISK_NOT_ACTIVE(409, "그 지역에 발효 중인 특보가 없습니다.", "No active risk event in the region."),

    // ── 안내 · 추천 · 안내문 ──
    NOT_FOUND_GUIDANCE_CASE(404, "안내를 찾을 수 없습니다.", "Guidance case not found."),
    GUIDANCE_LINK_EXPIRED(410, "안내 링크가 만료되었습니다.", "Guidance link expired."),
    GUIDANCE_CLOSED(409, "이미 종료된 안내입니다.", "Guidance case is closed."),
    NO_REGISTERED_LOCATION(400, "등록된 위치가 없습니다. 부모님 위치를 먼저 등록하세요.", "Elder has no registered location."),
    NO_SHELTER_FOR_RISK_TYPE(400, "미세먼지는 쉼터 추천이 없습니다. 폭염 또는 한파만 됩니다.", "No shelter recommendation for this risk type."),
    NOT_FOUND_RECOMMENDATION(404, "추천 기록을 찾을 수 없습니다.", "Recommendation not found."),

    // ── 발송 ──
    NOT_FOUND_NOTIFICATION(404, "발송 기록을 찾을 수 없습니다.", "Notification not found."),
    NOT_RETRYABLE(409, "실패(FAILED) 상태만 재시도할 수 있습니다.", "Only failed notifications can be retried."),
    RETRY_LIMIT_REACHED(409, "재시도 3회를 모두 썼습니다.", "Retry limit reached."),

    // ── LLM 기록 ──
    NOT_FOUND_LLM_EXECUTION(404, "LLM 기록을 찾을 수 없습니다.", "LLM execution not found."),
    ;

    private final int status;
    private final String ko;
    private final String en;

    /** 응답 JSON 의 code 칸에 나가는 값 (enum 이름 그대로) */
    public String getCode() {
        return name();
    }
}
