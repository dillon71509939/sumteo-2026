package kr.ac.kopo.sumteo.error.exception;

import kr.ac.kopo.sumteo.error.ErrorCode;

/** 보호자 연결(care_link) 에서 던지는 예외 */
public class CareLinkException extends BaseAppException {
    public CareLinkException(ErrorCode code) { super(code); }
    public CareLinkException(ErrorCode code, String detail) { super(code, detail); }
}
