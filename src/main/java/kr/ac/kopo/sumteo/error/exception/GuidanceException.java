package kr.ac.kopo.sumteo.error.exception;

import kr.ac.kopo.sumteo.error.ErrorCode;

/** 안내(guidance_case) 에서 던지는 예외 */
public class GuidanceException extends BaseAppException {
    public GuidanceException(ErrorCode code) { super(code); }
    public GuidanceException(ErrorCode code, String detail) { super(code, detail); }
}
