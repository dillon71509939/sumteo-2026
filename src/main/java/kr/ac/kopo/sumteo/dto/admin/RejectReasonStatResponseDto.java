package kr.ac.kopo.sumteo.dto.admin;

/** 격리·확인필요 사유코드별 원문 건수 (F13 "격리 m — 사유별"). rejectReasonCode = E01 · E11 · E21 … */
public record RejectReasonStatResponseDto(String rejectReasonCode, long cnt) {}
