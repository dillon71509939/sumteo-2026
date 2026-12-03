package kr.ac.kopo.sumteo.dto.auth;

import jakarta.validation.constraints.*;

/** 로그인 요청. userId = 로그인 아이디, pwd = 비밀번호 (API 명세서 1번의 칸 이름 그대로) */
public record LoginUserRequestDto(
        @NotBlank String userId,
        @NotBlank String pwd
) {}
