package kr.ac.kopo.sumteo.dto.source;

import kr.ac.kopo.sumteo.constant.*;

/** mapped = false 면 LLM 이 표준 필드를 정하지 못한 것 → hint 를 보고 직접 정한다 */
public record CreateHeaderMapResponseDto(
        boolean mapped,
        Long headerMapId,
        String rawHeader,
        String mappedField,
        Origin origin,
        Long llmExecutionId,
        String hint
) {}
