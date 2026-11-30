package kr.ac.kopo.sumteo.constant;

/** LLM 결과를 쓰지 못한 이유 */
public enum LlmFailReason {
    TIMEOUT, PARSE_ERROR, UNKNOWN_FACT, MISSING_FACT, LIMIT_REACHED
}
