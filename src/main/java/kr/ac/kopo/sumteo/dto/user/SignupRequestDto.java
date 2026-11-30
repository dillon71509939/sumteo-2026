package kr.ac.kopo.sumteo.dto.user;

import jakarta.validation.constraints.*;

/** 보호자 회원가입 요청. @Valid 가 붙은 Controller 파라미터면 아래 규칙을 어길 때 400 INVALID_REQUEST */
public record SignupRequestDto(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_]{4,20}", message = "아이디는 영문·숫자 4~20자입니다.") String userId,
        @NotBlank @Size(min = 8, max = 50, message = "비밀번호는 8자 이상입니다.") String pwd,
        @NotBlank @Size(max = 50) String displayName,
        @Size(max = 20) String phone
) {}
