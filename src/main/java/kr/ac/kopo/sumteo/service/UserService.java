package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.constant.Role;
import kr.ac.kopo.sumteo.domain.AppUser;
import kr.ac.kopo.sumteo.dto.user.CheckLoginIdResponseDto;
import kr.ac.kopo.sumteo.dto.user.FindOneUsersResponseDto;
import kr.ac.kopo.sumteo.dto.user.SignupRequestDto;
import kr.ac.kopo.sumteo.dto.user.SignupResponseDto;
import kr.ac.kopo.sumteo.dto.user.UpdatePushTokenRequestDto;
import kr.ac.kopo.sumteo.dto.user.UpdatePushTokenResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.UserException;
import kr.ac.kopo.sumteo.repository.AppUserRepository;
import kr.ac.kopo.sumteo.util.TextUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** 회원가입 · 아이디 중복 확인 · 내 정보 · 앱 알림 토큰 (API 명세서 4~6번 + 12/5 추가한 중복 확인) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final AppUserRepository appUserRepository;
    private final BCryptPasswordEncoder encoder;

    /** 아이디 형식 — SignupRequestDto 의 userId 규칙과 같다 */
    private static final String LOGIN_ID_PATTERN = "[A-Za-z0-9_]{4,20}";

    /** 가입 화면의 "중복 확인": 형식이 맞고 아직 아무도 쓰지 않는 아이디인가. 가입할 때 signup() 이 한 번 더 확인한다 */
    public CheckLoginIdResponseDto checkLoginId(String userId) {
        if (userId == null || !userId.matches(LOGIN_ID_PATTERN)) {
            throw new UserException(ErrorCode.INVALID_REQUEST, "userId: 아이디는 영문·숫자 4~20자입니다.");
        }
        return new CheckLoginIdResponseDto(userId, !appUserRepository.existsByLoginId(userId));
    }

    /** 회원가입: 보호자(GUARDIAN)로만 만든다. 비밀번호는 BCrypt 로 바꿔 저장 */
    @Transactional
    public SignupResponseDto signup(SignupRequestDto request) {
        if (appUserRepository.existsByLoginId(request.userId())) {
            throw new UserException(ErrorCode.DUPLICATED_LOGIN_ID);
        }
        if (containsPhone(request.pwd(), request.phone())) {
            throw new UserException(ErrorCode.INVALID_REQUEST, "pwd: 비밀번호에 전화번호를 넣을 수 없습니다.");
        }
        // 한 전화번호로는 계정 하나만. 어떻게 치든 010-0000-0000 모양으로 맞춘 뒤 비교하고, 그 모양으로 저장한다
        String phone = TextUtil.normalizePhone(request.phone());
        if (appUserRepository.existsByPhoneIn(List.of(phone, phone.replace("-", "")))) {
            throw new UserException(ErrorCode.DUPLICATED_PHONE);
        }
        AppUser user = AppUser.builder()
                .loginId(request.userId())
                .passwordHash(encoder.encode(request.pwd()))
                .displayName(request.displayName())
                .phone(phone)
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

    /** 비밀번호에 전화번호 전체(01012345678)나 뒤 8자리(12345678)가 들어 있는가. 전화번호를 적지 않았으면 false */
    private static boolean containsPhone(String pwd, String phone) {
        String digits = phone == null ? "" : phone.replaceAll("\\D", "");
        return digits.length() >= 8 && (pwd.contains(digits) || pwd.contains(digits.substring(digits.length() - 8)));
    }

    private AppUser findUser(Long userId) {
        return appUserRepository.findById(userId)
                .orElseThrow(() -> new UserException(ErrorCode.NOT_FOUND_USER));
    }
}
