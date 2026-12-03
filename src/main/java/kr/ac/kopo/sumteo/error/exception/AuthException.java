package kr.ac.kopo.sumteo.error.exception;

import kr.ac.kopo.sumteo.error.ErrorCode;

public class AuthException extends BaseAppException {
    public AuthException(ErrorCode code) { super(code); }
    public AuthException(ErrorCode code, String detail) { super(code, detail); }
}
