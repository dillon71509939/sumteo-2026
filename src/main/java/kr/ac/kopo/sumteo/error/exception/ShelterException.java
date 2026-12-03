package kr.ac.kopo.sumteo.error.exception;

import kr.ac.kopo.sumteo.error.ErrorCode;

/** 쉼터(shelter · shelter_schedule) 에서 던지는 예외 */
public class ShelterException extends BaseAppException {
    public ShelterException(ErrorCode code) { super(code); }
    public ShelterException(ErrorCode code, String detail) { super(code, detail); }
}
