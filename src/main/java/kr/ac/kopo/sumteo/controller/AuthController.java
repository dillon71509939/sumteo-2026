package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.dto.auth.LoginUserRequestDto;
import kr.ac.kopo.sumteo.dto.auth.LogoutResponseDto;
import kr.ac.kopo.sumteo.dto.auth.RefreshTokenRequestDto;
import kr.ac.kopo.sumteo.service.AuthService;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "인증 (Auth)", description = "로그인(JWT 발급) · 토큰 재발급 · 로그아웃 — API 명세서 1~3")
@RestController
@RequiredArgsConstructor
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "로그인", description = """
            아이디·비밀번호가 맞으면 토큰 2개를 발급합니다. **인증 불필요**
            받은 `accessToken` 을 이후 요청 헤더에 `Authorization: Bearer {accessToken}` 으로 넣습니다.
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { refreshToken, accessToken, userId, role, displayName }"),
            @ApiResponse(responseCode = "400", description = "FAILURE_LOGIN (아이디 없음·비밀번호 틀림을 구분하지 않음)")
    })
    @SecurityRequirements            // Swagger 에서 이 API 는 자물쇠(토큰) 없이 표시
    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginUserRequestDto request) {
        return ResponseUtil.SUCCESS(authService.login(request));
    }

    @Operation(summary = "토큰 재발급", description = "refreshToken 이 유효하면 새 accessToken 을 줍니다. **인증 불필요**")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { accessToken }"),
            @ApiResponse(responseCode = "401", description = "INVALID_JWT · JWT_EXPIRED (refreshToken 이 아니거나 만료)")
    })
    @SecurityRequirements
    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(@Valid @RequestBody RefreshTokenRequestDto request) {
        return ResponseUtil.SUCCESS(authService.refresh(request));
    }

    @Operation(summary = "로그아웃", description = "서버는 토큰을 기억하지 않습니다. 클라이언트가 토큰을 지우면 로그아웃입니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { loggedOut: true }"),
            @ApiResponse(responseCode = "401", description = "토큰 없음·만료·변조")
    })
    @PostMapping("/logout")
    public ResponseEntity<?> logout() {
        return ResponseUtil.SUCCESS(new LogoutResponseDto(true));
    }
}
