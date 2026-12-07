package kr.ac.kopo.sumteo.dto.source;

import java.util.List;

/**
 * 원문 목록(한 쪽) + 검사 결과별 전체 건수.
 * page 지금 쪽(1부터) · size 한 쪽의 건수 · total 조건(status · batchId)에 맞는 전체 건수 → 화면이 "3 / 26쪽"을 그린다
 */
public record FindSourceRecordsResponseDto(
        List<FindAllSourceRecordResponseDto> records,
        List<ValidationCountResponseDto> counts,
        int page,
        int size,
        long total
) {}
