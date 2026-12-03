package kr.ac.kopo.sumteo.dto.user;

import kr.ac.kopo.sumteo.domain.AppUser;
import lombok.Getter;

import java.time.LocalDateTime;

/** 내 정보 응답. 엔티티(AppUser)를 그대로 내보내지 않는다 — passwordHash·pushToken 같은 칸이 응답에 섞이지 않게 */
@Getter
public class FindOneUsersResponseDto {
    private final Long userId;
    private final String loginId;
    private final String displayName;
    private final String phone;
    private final String roleCode;
    private final boolean hasPushToken;
    private final LocalDateTime createdAt;

    public FindOneUsersResponseDto(AppUser user) {
        this.userId = user.getUserId();
        this.loginId = user.getLoginId();
        this.displayName = user.getDisplayName();
        this.phone = user.getPhone();
        this.roleCode = user.getRole().name();
        this.hasPushToken = user.getPushToken() != null;
        this.createdAt = user.getCreatedAt();
    }
}
