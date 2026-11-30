package kr.ac.kopo.sumteo.error.exception;

import kr.ac.kopo.sumteo.error.ErrorCode;

/** 데이터 수집(source_record · source_header_map) 에서 던지는 예외 */
public class SourceException extends BaseAppException {
    public SourceException(ErrorCode code) { super(code); }
    public SourceException(ErrorCode code, String detail) { super(code, detail); }
}
