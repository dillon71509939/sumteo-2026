package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.dto.user.SignupRequestDto;
import kr.ac.kopo.sumteo.dto.user.UpdatePushTokenRequestDto;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.service.UserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "회원 (User)", description = "보호자 회원가입 · 아이디 중복 확인 · 내 정보 · 앱 알림 토큰 — API 명세서 4~6 + 중복 확인(12/5 추가)")
@RestController
@RequiredArgsConstructor
@RequestMapping("/users")
public class UserController {

    private final UserService userService;

    @Operation(summary = "회원가입", description = "보호자(GUARDIAN)로 가입합니다. **인증 불필요**")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { userId }"),
            @ApiResponse(responseCode = "400", description = "INVALID_REQUEST (아이디 형식, 비밀번호 8자 미만·대문자나 특수문자 없음·전화번호 포함, 이름에 숫자·기호·한영 혼용, 전화번호 없음·형식)"),
            @ApiResponse(responseCode = "409", description = "DUPLICATED_LOGIN_ID (이미 있는 아이디) · DUPLICATED_PHONE (이미 가입된 휴대전화 번호)")
    })
    @SecurityRequirements
    @PostMapping
    public ResponseEntity<?> signup(@Valid @RequestBody SignupRequestDto request) {
        return ResponseUtil.SUCCESS(userService.signup(request));
    }

    @Operation(summary = "아이디 중복 확인", description = "가입 화면에서 아이디를 쓸 수 있는지 미리 확인합니다. **인증 불필요**")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { userId, available }"),
            @ApiResponse(responseCode = "400", description = "INVALID_REQUEST (아이디 형식)")
    })
    @SecurityRequirements
    @GetMapping("/check-id")
    public ResponseEntity<?> checkLoginId(@RequestParam String userId) {
        return ResponseUtil.SUCCESS(userService.checkLoginId(userId));
    }

    @Operation(summary = "내 정보", description = "토큰의 userId 로 내 정보를 조회합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { userId, loginId, displayName, phone, roleCode, hasPushToken, createdAt }"),
            @ApiResponse(responseCode = "401", description = "토큰 없음·만료·변조")
    })
    @GetMapping("/me")
    public ResponseEntity<?> findOne(@AuthenticationPrincipal JwtPrincipal loginUser) {
        return ResponseUtil.SUCCESS(userService.findOneUser(loginUser.getUserId()));
    }

    @Operation(summary = "앱 알림 토큰 등록·삭제", description = "FCM 기기 토큰을 저장합니다. 비워 보내면 지웁니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: { saved }")})
    @PutMapping("/me/push-token")
    public ResponseEntity<?> updatePushToken(@AuthenticationPrincipal JwtPrincipal loginUser,
                                             @Valid @RequestBody UpdatePushTokenRequestDto request) {
        return ResponseUtil.SUCCESS(userService.updatePushToken(loginUser.getUserId(), request));
    }
}
