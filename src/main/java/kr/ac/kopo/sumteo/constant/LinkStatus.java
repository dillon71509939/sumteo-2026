package kr.ac.kopo.sumteo.constant;

/** 보호자↔부모님 연결 상태 (care_link.status_code). 추가 보호자는 관리자 승인 전까지 RELEASED 로 둔다 */
public enum LinkStatus {
    ACTIVE, RELEASED
}
