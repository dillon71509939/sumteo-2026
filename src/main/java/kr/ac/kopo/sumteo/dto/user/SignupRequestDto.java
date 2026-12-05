package kr.ac.kopo.sumteo.dto.user;

import jakarta.validation.constraints.*;

/**
 * 보호자 회원가입 요청. @Valid 가 붙은 Controller 파라미터면 아래 규칙을 어길 때 400 INVALID_REQUEST.
 * 화면(app/index.html)도 같은 규칙으로 먼저 검사하지만, 화면을 거치지 않는 요청이 있으므로 서버에서 다시 본다.
 *   - 비밀번호: 8자 이상 + 영문 대문자나 특수문자가 하나 이상. "전화번호를 넣지 않는다"는 두 칸을 같이 봐야 해서 UserService 에서 검사한다
 *   - 이름: 한글 2~10자 또는 영문 2~20자 (한글·영문을 섞을 수 없고 숫자·기호 불가. 영문은 낱말 사이 빈칸 하나 허용)
 *   - 전화번호: 필수. 휴대전화 형식 (부모님 등록과 같은 규칙)
 */
public record SignupRequestDto(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_]{4,20}", message = "아이디는 영문·숫자 4~20자입니다.") String userId,
        @NotBlank @Size(min = 8, max = 50, message = "비밀번호는 8자 이상입니다.")
        @Pattern(regexp = ".*[A-Z\\p{Punct}].*", message = "비밀번호에는 영문 대문자나 특수문자가 하나 이상 있어야 합니다.") String pwd,
        @NotBlank @Size(min = 2, max = 20, message = "이름은 2~20자입니다.")
        @Pattern(regexp = "[가-힣]{2,10}|[A-Za-z]+( [A-Za-z]+)*", message = "이름은 한글 2~10자 또는 영문 2~20자입니다. 섞어 쓰거나 숫자·기호를 넣을 수 없습니다.") String displayName,
        @NotBlank(message = "휴대전화 번호를 적어 주세요.")
        @Pattern(regexp = "01[016789][- ]?\\d{3,4}[- ]?\\d{4}", message = "휴대전화 번호 형식이 아닙니다. 예: 010-1234-5678") String phone
) {}
