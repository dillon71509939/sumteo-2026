package kr.ac.kopo.sumteo.error.exception;

import kr.ac.kopo.sumteo.error.ErrorCode;

/** 부모님(elder_profile) 에서 던지는 예외 */
public class ElderException extends BaseAppException {
    public ElderException(ErrorCode code) { super(code); }
    public ElderException(ErrorCode code, String detail) { super(code, detail); }
}
