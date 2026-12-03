package kr.ac.kopo.sumteo.dto.admin;

import kr.ac.kopo.sumteo.constant.Role;
import kr.ac.kopo.sumteo.domain.AppUser;
import java.time.LocalDateTime;
import java.util.List;

public record FindAllUserResponseDto(List<Row> users, long total, int page, int totalPages) {
    public record Row(Long userId, String loginId, String displayName, Role role, LocalDateTime createdAt) {
        public Row(AppUser user) {
            this(user.getUserId(), user.getLoginId(), user.getDisplayName(), user.getRole(), user.getCreatedAt());
        }
    }
}
