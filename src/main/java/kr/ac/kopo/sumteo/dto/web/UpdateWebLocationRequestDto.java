package kr.ac.kopo.sumteo.dto.web;

import jakarta.validation.constraints.*;

/** 부모님 브라우저가 보낸 현재 위치. accuracyM = 오차(m) */
public record UpdateWebLocationRequestDto(
        @NotNull Double lat,
        @NotNull Double lng,
        Double accuracyM
) {}
