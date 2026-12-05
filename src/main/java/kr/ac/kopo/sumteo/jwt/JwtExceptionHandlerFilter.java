package kr.ac.kopo.sumteo.jwt;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import kr.ac.kopo.sumteo.constant.ResponseStatus;
import kr.ac.kopo.sumteo.dto.ResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.ErrorResponseDto;
import kr.ac.kopo.sumteo.error.exception.JwtException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * JwtFilter 바로 앞에서 JwtFilter 가 던진 JwtException 을 잡아 JSON 으로 응답한다.
 * 필터는 Controller 바깥이라 GlobalExceptionHandler(@RestControllerAdvice)가 잡지 못하기 때문에 필요하다.
 * 다만 토큰 없이 들어온 요청이 "사람이 브라우저 주소창에 친 주소"라면 JSON 대신 안내 화면을 보여 준다 (writeNotFoundPage).
 */
@Slf4j
public class JwtExceptionHandlerFilter extends OncePerRequestFilter {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final ClassPathResource NOT_FOUND_PAGE = new ClassPathResource("static/error/404.html");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        try {
            filterChain.doFilter(request, response);
        } catch (JwtException e) {
            if (e.getErrorCode() == ErrorCode.FAILURE_JWT_VERIFIED && writeNotFoundPage(request, response)) {
                return;
            }
            log.warn("[JwtException] {} {} → {}", request.getMethod(), request.getRequestURI(), e.getErrorCode());
            writeError(response, e.getErrorCode().getStatus(), new ErrorResponseDto(e.getErrorCode()));
        }
    }

    /**
     * 사람이 브라우저 주소창으로 들어온 요청(GET + Accept: text/html)이면 안내 화면(static/error/404.html)을 쓰고 true 를 돌려준다.
     * 화면의 fetch · Swagger · 점검 프로그램은 text/html 을 바라지 않으므로 false → 전과 같이 JSON 을 받는다.
     */
    static boolean writeNotFoundPage(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String accept = request.getHeader("Accept");
        if (!"GET".equals(request.getMethod()) || accept == null || !accept.contains("text/html") || !NOT_FOUND_PAGE.exists()) {
            return false;
        }
        response.setStatus(404);
        response.setContentType("text/html;charset=UTF-8");
        NOT_FOUND_PAGE.getInputStream().transferTo(response.getOutputStream());
        return true;
    }

    /** EntryPoint·AccessDeniedHandler 도 같은 모양으로 쓰도록 static 으로 열어 둔다 */
    static void writeError(HttpServletResponse response, int status, ErrorResponseDto body) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(OBJECT_MAPPER.writeValueAsString(new ResponseDto<>(ResponseStatus.ERROR, status, body)));
    }
}
