package kr.ac.kopo.sumteo.error.exception;

import kr.ac.kopo.sumteo.error.ErrorCode;

/** 쉼터 추천(recommendation_run) 에서 던지는 예외 */
public class RecommendationException extends BaseAppException {
    public RecommendationException(ErrorCode code) { super(code); }
    public RecommendationException(ErrorCode code, String detail) { super(code, detail); }
}
