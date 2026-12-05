package kr.ac.kopo.sumteo.jwt;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.ErrorResponseDto;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Security 규칙에서 "로그인 안 됨"으로 막힌 요청(401)도 우리 JSON 모양으로 응답한다.
 * 다만 사람이 브라우저 주소창에 없는 주소를 쳐서 들어온 경우(GET + Accept: text/html)에는 JSON 대신 안내 화면을 보여 준다.
 * 화면의 fetch 나 Swagger · 점검 프로그램이 보내는 요청은 text/html 을 바라지 않으므로 전과 같이 401 JSON 을 받는다.
 */
@Component
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private static final ClassPathResource NOT_FOUND_PAGE = new ClassPathResource("static/error/404.html");

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        String accept = request.getHeader("Accept");
        if ("GET".equals(request.getMethod()) && accept != null && accept.contains("text/html") && NOT_FOUND_PAGE.exists()) {
            response.setStatus(404);
            response.setContentType("text/html;charset=UTF-8");
            NOT_FOUND_PAGE.getInputStream().transferTo(response.getOutputStream());
            return;
        }
        JwtExceptionHandlerFilter.writeError(response, 401, new ErrorResponseDto(ErrorCode.FAILURE_JWT_VERIFIED));
    }
}
