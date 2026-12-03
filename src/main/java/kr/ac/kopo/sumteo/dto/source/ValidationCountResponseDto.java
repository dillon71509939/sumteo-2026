package kr.ac.kopo.sumteo.dto.source;

import kr.ac.kopo.sumteo.constant.*;

/** 검사 결과별 원문 건수 */
public record ValidationCountResponseDto(ValidationStatus validationStatus, long cnt) {}
