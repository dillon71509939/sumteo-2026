package kr.ac.kopo.sumteo.dto.shelter;

import kr.ac.kopo.sumteo.constant.*;

import java.time.LocalTime;

/** applied = true 면 읽은 연장 시각을 시간표에 넣은 것. false 면 hint 에 이유 */
public record ParseScheduleResponseDto(
        boolean applied,
        Long scheduleId,
        String remark,
        ConditionCode condition,
        LocalTime extendedClosesAt,
        Origin origin,
        Long llmExecutionId,
        String hint
) {}
