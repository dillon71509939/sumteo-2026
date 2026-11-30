package kr.ac.kopo.sumteo.dto.guidance;

import java.util.List;

public record GenerateGuidanceCaseResponseDto(List<Long> createdCaseIds, int count) {}
