package kr.ac.kopo.sumteo.dto.shelter;

/** 비고 해석 요청. remark 를 비우면 그 쉼터 원문의 비고 칸을 쓴다 */
public record ParseScheduleRequestDto(String remark) {}
