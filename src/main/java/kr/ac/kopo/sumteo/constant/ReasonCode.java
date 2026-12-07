package kr.ac.kopo.sumteo.constant;

/** 후보가 빠진 이유 (candidate_evaluation.reason_codes 에 이름 그대로 저장) */
public enum ReasonCode {
    COORDINATE_SUSPECT, TOO_FAR, MEMBER_ONLY, HOURS_UNKNOWN, CLOSED_AT_WINDOW, ELIGIBILITY_UNKNOWN, OVER_LIMIT,
    /** 이미 고른 곳과 같은 장소 — 공공데이터에 같은 건물이 이름만 달리해 두 번 올라온 경우 */
    SAME_PLACE,
    /** 직선으로는 가깝지만 실제 길로 걸으면 너무 먼 곳 (설정 max-walk-minutes, 기본 20분) */
    WALK_TOO_FAR
}
