package kr.ac.kopo.sumteo.constant;

/** LLM 을 쓰는 3곳: ① 열 이름 맞추기 ② 비고 해석 ③ 안내문(1차·2차·해제) */
public enum LlmUseCase {
    HEADER_MAP, REMARK_PARSE, MESSAGE_FIRST, MESSAGE_ESCALATION, MESSAGE_LIFTED
}
