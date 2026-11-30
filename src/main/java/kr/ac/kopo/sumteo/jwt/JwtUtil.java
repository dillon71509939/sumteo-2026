package kr.ac.kopo.sumteo.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import kr.ac.kopo.sumteo.constant.Role;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.JwtException;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.List;

/**
 * JWT 만들기(로그인할 때)와 검증하기(요청마다).
 *
 * 토큰 = 헤더.내용(claims).서명
 *  - 내용: userId, loginId, role, 만료 시각 ... (누구나 Base64 로 풀어 볼 수 있다 → 비밀번호는 절대 넣지 않는다)
 *  - 서명: 서버만 아는 secret 으로 만든다 → 내용을 한 글자라도 바꾸면 서명이 맞지 않아 거절된다
 */
@Component
public class JwtUtil implements InitializingBean {

    @Value("${jwt.issuer}")
    private String issuer;
    @Value("${jwt.secret}")
    private String secret;
    @Value("${jwt.access-token-validity-in-seconds}")
    private long accessTokenValidityInSeconds;
    @Value("${jwt.refresh-token-validity-in-seconds}")
    private long refreshTokenValidityInSeconds;   // (숨터 추가) API 명세서 2번 "토큰 재발급"용

    private SecretKey key;

    private static final String TYPE_ACCESS = "access";
    private static final String TYPE_REFRESH = "refresh";

    /** 스프링이 @Value 를 다 채운 뒤 한 번 불러 준다 → 글자 secret 을 서명용 열쇠로 바꿔 둔다 */
    @Override
    public void afterPropertiesSet() {
        key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
    }

    public long getAccessTokenValidityInSeconds() {
        return accessTokenValidityInSeconds;
    }

    /** 로그인 성공 시 access token 발급 (요청마다 헤더에 붙이는 토큰, 1시간) */
    public String createToken(JwtPrincipal principal) {
        return createToken(principal, TYPE_ACCESS, accessTokenValidityInSeconds);
    }

    /** (숨터 추가) refresh token 발급: access token 이 만료됐을 때 새로 받는 데만 쓰는 토큰 (7일) */
    public String createRefreshToken(JwtPrincipal principal) {
        return createToken(principal, TYPE_REFRESH, refreshTokenValidityInSeconds);
    }

    private String createToken(JwtPrincipal principal, String type, long validityInSeconds) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + validityInSeconds * 1000);
        return Jwts.builder()
                .subject(String.valueOf(principal.getUserId()))
                .issuer(issuer)
                .claim("userId", principal.getUserId())
                .claim("loginId", principal.getLoginId())
                .claim("role", principal.getRole())
                .claim("type", type)      // access 인지 refresh 인지
                .issuedAt(now)
                .expiration(exp)
                .signWith(key)            // HS256 (secret 길이에 맞춰 자동 선택)
                .compact();
    }

    /** 서명·만료를 검사하고 내용(claims)을 돌려준다. 문제가 있으면 우리 JwtException(401) */
    public Claims validateToken(String token) {
        try {
            return Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(token).getPayload();   // 서명·만료를 한 번에 확인
        } catch (ExpiredJwtException e) {
            throw new JwtException(ErrorCode.JWT_EXPIRED);
        } catch (io.jsonwebtoken.JwtException | IllegalArgumentException e) {
            // 서명 불일치, 모양이 깨진 토큰, 지원하지 않는 토큰 등
            throw new JwtException(ErrorCode.INVALID_JWT);
        }
    }

    /** (숨터 추가) 이 토큰이 API 호출용(access)인가. refresh 토큰으로는 API 를 부를 수 없게 JwtFilter 가 확인한다 */
    public boolean isAccessToken(Claims claims) {
        return TYPE_ACCESS.equals(claims.get("type", String.class));
    }

    /** (숨터 추가) refresh 토큰을 검증하고 그 주인을 돌려준다. access 토큰을 넣으면 거절 */
    public JwtPrincipal validateRefreshToken(String token) {
        Claims claims = validateToken(token);
        if (!TYPE_REFRESH.equals(claims.get("type", String.class))) {
            throw new JwtException(ErrorCode.INVALID_JWT);
        }
        return toPrincipal(claims);
    }

    private JwtPrincipal toPrincipal(Claims claims) {
        return new JwtPrincipal(claims.get("userId", Long.class),
                claims.get("loginId", String.class), claims.get("role", String.class));
    }

    /** 검증된 claims 로 Spring Security 의 인증 객체를 만든다 (DB 조회 없음) */
    public Authentication getAuthentication(Claims claims, String token) {
        String role = claims.get("role", String.class);
        JwtPrincipal principal = toPrincipal(claims);
        List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(Role.valueOf(role).role()));
        return new UserAuthentication(principal, token, authorities);
    }
}
