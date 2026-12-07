package kr.ac.kopo.sumteo.dto.source;

import jakarta.validation.constraints.*;

/** 재난안전데이터공유플랫폼에서 바로 수집. dataset = heat(무더위쉼터) 또는 cold(한파쉼터) */
public record FetchSourceRequestDto(
        @NotBlank @Pattern(regexp = "heat|cold") String dataset,
        @Min(1) Integer page,
        @Min(1) @Max(1000) Integer rows
) {}
