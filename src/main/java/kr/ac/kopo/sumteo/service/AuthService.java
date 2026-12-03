package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.domain.AppUser;
import kr.ac.kopo.sumteo.dto.auth.LoginUserRequestDto;
import kr.ac.kopo.sumteo.dto.auth.LoginUserResponseDto;
import kr.ac.kopo.sumteo.dto.auth.RefreshTokenRequestDto;
import kr.ac.kopo.sumteo.dto.auth.RefreshTokenResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.AuthException;
import kr.ac.kopo.sumteo.error.exception.UserException;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.jwt.JwtUtil;
import kr.ac.kopo.sumteo.repository.AppUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 로그인 · 토큰 재발급 (API 명세서 1~2번) */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {

    private final AppUserRepository appUserRepository;
    private final BCryptPasswordEncoder encoder;
    private final JwtUtil jwtUtil;

    /**
     * 로그인: 아이디로 찾고 → 비밀번호 비교 → 토큰 2개 발급.
     * "아이디가 없음"과 "비밀번호 틀림"을 같은 오류로 응답한다 — 어느 아이디가 가입돼 있는지 알려 주지 않으려고.
     */
    public LoginUserResponseDto login(LoginUserRequestDto request) {
        AppUser user = appUserRepository.findByLoginId(request.userId()).orElse(null);
        if (user == null || !encoder.matches(request.pwd(), user.getPasswordHash())) {
            throw new AuthException(ErrorCode.FAILURE_LOGIN);
        }
        JwtPrincipal principal = toPrincipal(user);
        log.info("로그인 | userId={}, role={}", user.getUserId(), user.getRole());
        return new LoginUserResponseDto(jwtUtil.createRefreshToken(principal), jwtUtil.createToken(principal),
                user.getUserId(), user.getRole().name(), user.getDisplayName());
    }

    /** 토큰 재발급: refreshToken 이 유효하면 새 accessToken 을 준다. 그 사이 탈퇴·권한 변경이 있었을 수 있어 DB 를 다시 본다 */
    public RefreshTokenResponseDto refresh(RefreshTokenRequestDto request) {
        JwtPrincipal old = jwtUtil.validateRefreshToken(request.refreshToken());
        AppUser user = appUserRepository.findById(old.getUserId())
                .orElseThrow(() -> new UserException(ErrorCode.NOT_FOUND_USER));
        return new RefreshTokenResponseDto(jwtUtil.createToken(toPrincipal(user)));
    }

    private JwtPrincipal toPrincipal(AppUser user) {
        return new JwtPrincipal(user.getUserId(), user.getLoginId(), user.getRole().name());
    }
}
