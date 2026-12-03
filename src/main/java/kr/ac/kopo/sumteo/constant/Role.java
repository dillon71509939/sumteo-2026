package kr.ac.kopo.sumteo.constant;

/**
 * 사용자 권한. DB app_user.role_code 칸에 이름(GUARDIAN·ADMIN)이 글자로 저장된다.
 * Spring Security 는 권한 이름 앞에 "ROLE_" 이 붙어 있어야 hasRole("ADMIN") 과 비교한다.
 */
public enum Role {
    GUARDIAN,  // 보호자(자녀): 부모님 등록, 안내 내역 조회
    ADMIN;     // 관리자: 데이터 수집, 특보 발효, 발송·LLM 기록 확인

    public String role() {
        return "ROLE_" + this.name();
    }
}
