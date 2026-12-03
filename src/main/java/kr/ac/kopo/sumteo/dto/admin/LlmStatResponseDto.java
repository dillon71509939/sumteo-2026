package kr.ac.kopo.sumteo.dto.admin;

import kr.ac.kopo.sumteo.constant.*;

/** LLM 쓰임새별 통계 */
public record LlmStatResponseDto(LlmUseCase useCase, long cnt, Long fallback, Long factFail, Double avgMs) {}
