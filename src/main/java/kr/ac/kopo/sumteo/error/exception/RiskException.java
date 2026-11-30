package kr.ac.kopo.sumteo.error.exception;

import kr.ac.kopo.sumteo.error.ErrorCode;

/** 특보(risk_event) 에서 던지는 예외 */
public class RiskException extends BaseAppException {
    public RiskException(ErrorCode code) { super(code); }
    public RiskException(ErrorCode code, String detail) { super(code, detail); }
}
