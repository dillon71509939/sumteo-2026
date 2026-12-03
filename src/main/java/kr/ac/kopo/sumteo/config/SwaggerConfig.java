package kr.ac.kopo.sumteo.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Swagger 화면 설정. 오른쪽 위 Authorize 버튼에 토큰을 넣으면 모든 요청에 Bearer 헤더가 붙는다 */
@Configuration
public class SwaggerConfig {

    private static final String SECURITY_SCHEME_NAME = "BearerAuth";

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("숨터 API")
                        .version("v3")
                        .description("""
                                ## 인증
                                - `POST /auth/login` 으로 받은 `accessToken` 을 오른쪽 위 **Authorize** 에 넣습니다 (Bearer 없이 토큰만).
                                - 토큰 없이 쓸 수 있는 API: `/auth/login`, `/auth/refresh`, `POST /users`(회원가입), `/w/{token}`(부모님 문자 링크), Swagger

                                ## 공통 응답
                                - 성공: `{"status":"SUCCESS","code":200,"data":...}`
                                - 실패: `{"status":"ERROR","code":404,"data":{"code":"NOT_FOUND_ELDER","ko":"…","en":"…","detail":null}}`

                                """))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME))
                .components(new Components().addSecuritySchemes(SECURITY_SCHEME_NAME,
                        new SecurityScheme()
                                .name(SECURITY_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("로그인 응답의 accessToken 값")));
    }
}
