package kr.ac.kopo.sumteo.constant;

/** 들어온 특보 1건을 어떻게 처리했나 (DB 에 저장하지 않고 응답에만 쓴다) */
public enum RiskAction {
    ISSUED, UPGRADED, DUPLICATE, LIFTED, NOT_ACTIVE
}
