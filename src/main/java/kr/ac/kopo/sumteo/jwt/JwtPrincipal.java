package kr.ac.kopo.sumteo.jwt;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * "지금 요청을 보낸 사람" 정보. JwtFilter 가 토큰을 풀어 만들고 SecurityContext 에 넣어 둔다.
 * Controller 에서는 @AuthenticationPrincipal JwtPrincipal loginUser 로 바로 꺼내 쓴다.
 * DB 를 다시 조회하지 않아도 되도록 자주 쓰는 값(userId·loginId·role)을 토큰에 담아 둔다.
 */
@Getter
@AllArgsConstructor
public class JwtPrincipal {
    private Long userId;
    private String loginId;   // 로그인 아이디
    private String role;      // "ADMIN" 또는 "GUARDIAN"

    public boolean isAdmin() {
        return "ADMIN".equals(role);
    }
}
