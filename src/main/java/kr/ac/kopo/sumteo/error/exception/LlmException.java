package kr.ac.kopo.sumteo.error.exception;

import kr.ac.kopo.sumteo.error.ErrorCode;

/** LLM 기록(llm_execution) 에서 던지는 예외 */
public class LlmException extends BaseAppException {
    public LlmException(ErrorCode code) { super(code); }
    public LlmException(ErrorCode code, String detail) { super(code, detail); }
}
