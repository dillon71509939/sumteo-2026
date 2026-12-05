package kr.ac.kopo.sumteo.jwt;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.ErrorResponseDto;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Security 규칙에서 "로그인 안 됨"으로 막힌 요청(401)도 우리 JSON 모양으로 응답한다.
 * 다만 사람이 브라우저 주소창으로 들어온 경우에는 JSON 대신 안내 화면을 보여 준다 (JwtExceptionHandlerFilter.writeNotFoundPage).
 */
@Component
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        if (JwtExceptionHandlerFilter.writeNotFoundPage(request, response)) {
            return;
        }
        JwtExceptionHandlerFilter.writeError(response, 401, new ErrorResponseDto(ErrorCode.FAILURE_JWT_VERIFIED));
    }
}
