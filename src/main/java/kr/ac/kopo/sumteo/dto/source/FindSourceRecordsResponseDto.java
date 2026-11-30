package kr.ac.kopo.sumteo.dto.source;

import java.util.List;

/** 원문 목록 + 검사 결과별 전체 건수 */
public record FindSourceRecordsResponseDto(
        List<FindAllSourceRecordResponseDto> records,
        List<ValidationCountResponseDto> counts
) {}
