package kr.ac.kopo.sumteo.dto.auth;

import jakarta.validation.constraints.*;

public record RefreshTokenRequestDto(@NotBlank String refreshToken) {}
