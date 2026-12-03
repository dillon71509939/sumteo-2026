package kr.ac.kopo.sumteo.error;

import lombok.Getter;

/**
 * 실패 응답의 data 부분.
 * { "code": "NOT_FOUND_ROOM", "ko": "스터디룸을 찾을 수 없습니다.", "en": "Room not found.", "detail": null }
 */
@Getter
public class ErrorResponseDto {

    private final String code;
    private final String ko;
    private final String en;
    /** 오류 부가 정보 (없으면 null). 예: 겹치는 예약 번호 */
    private final String detail;

    public ErrorResponseDto(ErrorCode errorCode) {
        this(errorCode, null);
    }

    public ErrorResponseDto(ErrorCode errorCode, String detail) {
        this.code = errorCode.getCode();
        this.ko = errorCode.getKo();
        this.en = errorCode.getEn();
        this.detail = detail;
    }
}
