package kr.ac.kopo.sumteo.jwt;

import org.springframework.util.AntPathMatcher;

import java.util.Arrays;

/**
 * 토큰 없이 들어올 수 있는 주소 목록.
 * SecurityConfig(permitAll) 와 JwtFilter(토큰 검사 생략)가 같은 목록을 쓴다.
 * 두 곳에 따로 적으면 한쪽만 고쳐서 "열어 뒀는데 토큰을 요구"하는 일이 생기므로 여기서만 관리한다.
 */
public final class SecurityPaths {

    public static final String[] PUBLIC = {
            "/auth/login",
            "/auth/refresh",
            "/users",               // 회원가입(POST /users). "/users/me" 는 여기에 걸리지 않는다
            "/users/check-id",      // 가입 화면의 아이디 중복 확인
            "/w/**",                // 부모님 문자 링크: 로그인이 없고 주소의 토큰이 신분증이다
            // 화면 파일(HTML·JS·CSS). 화면이 부르는 API 는 아래 목록에 없으므로 토큰이 필요하다
            "/", "/app", "/app/", "/app/index.html", "/admin", "/admin/", "/admin/index.html",
            "/common.js", "/common.css", "/config.js", "/vendor/**", "/favicon.ico",
            "/health",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/v3/api-docs",
            "/v3/api-docs/**",
    };

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private SecurityPaths() {
    }

    public static boolean isPublic(String requestURI) {
        return Arrays.stream(PUBLIC).anyMatch(pattern -> MATCHER.match(pattern, requestURI));
    }
}
