package kr.ac.kopo.sumteo.dto.guidance;

import jakarta.validation.constraints.*;

public record GenerateGuidanceCaseRequestDto(@NotNull Long riskEventId) {}
