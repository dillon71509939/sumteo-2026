package kr.ac.kopo.sumteo.constant;

/** 이용 자격. OPEN 누구나 / MEMBER_ONLY 회원제(바로 추천에서 빠지고, 다른 곳이 없을 때만 조건부로 안내) / UNKNOWN 미상(추천 시 미확인) */
public enum EligibilityCode {
    OPEN, MEMBER_ONLY, UNKNOWN
}
