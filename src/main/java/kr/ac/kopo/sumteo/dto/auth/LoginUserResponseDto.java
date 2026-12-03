package kr.ac.kopo.sumteo.dto.auth;

/**
 * 로그인 성공. accessToken 은 이후 모든 요청의 Authorization: Bearer {accessToken} 에 넣는다 (1시간).
 * refreshToken 은 accessToken 이 만료됐을 때 POST /auth/refresh 로 새로 받는 데만 쓴다 (7일).
 */
public record LoginUserResponseDto(
        String refreshToken,
        String accessToken,
        Long userId,
        String role,
        String displayName
) {}
