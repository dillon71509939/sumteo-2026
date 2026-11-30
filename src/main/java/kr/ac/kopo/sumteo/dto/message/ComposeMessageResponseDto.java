package kr.ac.kopo.sumteo.dto.message;

import kr.ac.kopo.sumteo.constant.*;

/** origin: RULE = 기본 문장(템플릿), LLM = LLM 이 쓴 문장 */
public record ComposeMessageResponseDto(
        String text,
        Origin origin,
        Long llmExecutionId,
        int selectedCount
) {}
