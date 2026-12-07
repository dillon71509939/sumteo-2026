package kr.ac.kopo.sumteo.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 관리자가 사용자 이름·전화번호를 고칠 때 (본인이 요청한 오타 · 번호 변경을 대신 고쳐 주는 용도 — 사용자 화면에는 수정 기능이 없다).
 * 이름·전화번호 규칙은 회원가입(SignupRequestDto)과 같다. 전화번호는 관리자 계정만 비울 수 있고(AdminService 에서 검사),
 * "한 번호 한 계정"도 가입 때와 같이 지킨다.
 * previous… = 화면을 열었을 때의 값. 그 사이 다른 관리자가 고쳤으면 409 USER_PROFILE_CHANGED
 */
public record UpdateUserProfileRequestDto(
        @NotBlank @Size(min = 2, max = 20, message = "이름은 2~20자입니다.")
        @Pattern(regexp = "[가-힣]{2,10}|[A-Za-z]+( [A-Za-z]+)*", message = "이름은 한글 2~10자 또는 영문 2~20자입니다. 섞어 쓰거나 숫자·기호를 넣을 수 없습니다.") String displayName,
        @Pattern(regexp = "|01[016789][- ]?\\d{3,4}[- ]?\\d{4}", message = "휴대전화 번호 형식이 아닙니다. 예: 010-1234-5678") String phone,
        @NotNull @Size(max = 50) String previousDisplayName,
        @Size(max = 20) String previousPhone
) {}
