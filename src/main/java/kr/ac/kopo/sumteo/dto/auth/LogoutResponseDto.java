package kr.ac.kopo.sumteo.dto.auth;

/** 서버는 토큰을 기억하지 않으므로(JWT) 로그아웃은 "클라이언트가 토큰을 버린다"는 뜻이다 */
public record LogoutResponseDto(boolean loggedOut) {}
