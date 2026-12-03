package kr.ac.kopo.sumteo.dto.recommendation;

import kr.ac.kopo.sumteo.constant.*;

import java.util.List;

public record CreateRecommendationResponseDto(
        Long runId,
        ResultCode resultCode,
        List<CandidateResponseDto> candidates
) {}
