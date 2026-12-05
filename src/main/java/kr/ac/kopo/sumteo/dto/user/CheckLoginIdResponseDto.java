package kr.ac.kopo.sumteo.dto.user;

/** 아이디 중복 확인 결과. available = true 면 가입에 쓸 수 있는 아이디 */
public record CheckLoginIdResponseDto(String userId, boolean available) {}
