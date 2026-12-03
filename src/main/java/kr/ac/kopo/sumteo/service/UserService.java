package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.constant.Role;
import kr.ac.kopo.sumteo.domain.AppUser;
import kr.ac.kopo.sumteo.dto.user.FindOneUsersResponseDto;
import kr.ac.kopo.sumteo.dto.user.SignupRequestDto;
import kr.ac.kopo.sumteo.dto.user.SignupResponseDto;
import kr.ac.kopo.sumteo.dto.user.UpdatePushTokenRequestDto;
import kr.ac.kopo.sumteo.dto.user.UpdatePushTokenResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.UserException;
import kr.ac.kopo.sumteo.repository.AppUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원가입 · 내 정보 · 앱 알림 토큰 (API 명세서 4~6번) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final AppUserRepository appUserRepository;
    private final BCryptPasswordEncoder encoder;

    /** 회원가입: 보호자(GUARDIAN)로만 만든다. 비밀번호는 BCrypt 로 바꿔 저장 */
    @Transactional
    public SignupResponseDto signup(SignupRequestDto request) {
        if (appUserRepository.existsByLoginId(request.userId())) {
            throw new UserException(ErrorCode.DUPLICATED_LOGIN_ID);
        }
        AppUser user = AppUser.builder()
                .loginId(request.userId())
                .passwordHash(encoder.encode(request.pwd()))
                .displayName(request.displayName())
                .phone(request.phone())
                .role(Role.GUARDIAN)
                .build();
        appUserRepository.save(user);
        return new SignupResponseDto(user.getUserId());
    }

    public FindOneUsersResponseDto findOneUser(Long userId) {
        return new FindOneUsersResponseDto(findUser(userId));
    }

    @Transactional
    public UpdatePushTokenResponseDto updatePushToken(Long userId, UpdatePushTokenRequestDto request) {
        AppUser user = findUser(userId);
        boolean hasToken = request.pushToken() != null && !request.pushToken().isBlank();
        user.updatePushToken(hasToken ? request.pushToken() : null);   // save() 없이도 트랜잭션이 끝날 때 UPDATE 가 나간다 (변경 감지)
        return new UpdatePushTokenResponseDto(hasToken);
    }

    private AppUser findUser(Long userId) {
        return appUserRepository.findById(userId)
                .orElseThrow(() -> new UserException(ErrorCode.NOT_FOUND_USER));
    }
}
