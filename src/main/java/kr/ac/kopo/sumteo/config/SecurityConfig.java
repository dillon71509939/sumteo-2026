package kr.ac.kopo.sumteo.config;

import kr.ac.kopo.sumteo.jwt.JwtAccessDeniedHandler;
import kr.ac.kopo.sumteo.jwt.JwtAuthenticationEntryPoint;
import kr.ac.kopo.sumteo.jwt.JwtSecurityConfig;
import kr.ac.kopo.sumteo.jwt.JwtUtil;
import kr.ac.kopo.sumteo.jwt.SecurityPaths;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.ArrayList;
import java.util.List;

/**
 * 보안 설정 한 곳. "누가 어떤 주소에 들어올 수 있나"를 여기서 정한다.
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtUtil jwtUtil;
    private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;
    private final JwtAccessDeniedHandler jwtAccessDeniedHandler;

    @Value("${sumteo.cors-allowed-origins}")
    private String corsAllowedOrigins;   // (숨터 추가) 배포 서버에서 다른 주소의 화면을 허락할 때

    /** 비밀번호는 BCrypt 로 한 방향 암호화해서 저장한다 (원래 비밀번호로 되돌릴 수 없음) */
    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // 토큰 방식이라 쿠키 기반 공격(CSRF) 방어가 필요 없다
                .csrf(csrf -> csrf.disable())
                // 다른 주소(웹 화면)에서 부르는 것 허락 — 아래 corsConfigurationSource 사용
                .cors(Customizer.withDefaults())
                // 서버가 로그인 상태를 기억하지 않는다 (세션 없음). 요청마다 토큰으로 확인
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // 401·403 도 우리 JSON 모양으로
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(jwtAuthenticationEntryPoint)
                        .accessDeniedHandler(jwtAccessDeniedHandler))
                // 주소별 권한 규칙 — 위에서부터 먼저 맞는 규칙 하나만 적용된다
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(SecurityPaths.PUBLIC).permitAll()
                        // 관리자만: 관리자 콘솔 API, 데이터 수집
                        .requestMatchers("/admin/**", "/sources/**").hasRole("ADMIN")
                        // 관리자만: 특보 넣기 · 안내 다시 만들기 · 안내문 미리보기 · 발송·재시도 · 비고 해석
                        .requestMatchers(HttpMethod.POST, "/risk-events", "/guidance-cases/generate", "/messages/compose",
                                "/notifications/**", "/shelters/*/schedule/parse", "/shelters/schedule/refresh").hasRole("ADMIN")
                        // 그 밖은 로그인한 누구나. "내 부모님 것인가"는 주소로 알 수 없어서 Service 에서 검사한다
                        .anyRequest().authenticated())
                // JwtExceptionHandlerFilter · JwtFilter 끼워 넣기
                .with(new JwtSecurityConfig(jwtUtil), Customizer.withDefaults());

        return http.build();
    }

    /** 웹 화면(로컬 개발 주소)에서 이 API 를 부를 수 있게 허락 */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = new ArrayList<>(List.of("http://localhost:[*]", "http://127.0.0.1:[*]"));
        for (String origin : corsAllowedOrigins.split(",")) {
            if (!origin.isBlank()) {
                origins.add(origin.trim());
            }
        }
        configuration.setAllowedOriginPatterns(origins);
        configuration.addAllowedHeader("*");
        configuration.setAllowedMethods(
                List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowCredentials(false);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
