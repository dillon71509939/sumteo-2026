package kr.ac.kopo.sumteo.dto.admin;

import kr.ac.kopo.sumteo.constant.Role;
import kr.ac.kopo.sumteo.domain.AppUser;
import kr.ac.kopo.sumteo.util.TextUtil;
import java.time.LocalDateTime;
import java.util.List;

public record FindAllUserResponseDto(List<Row> users, long total, int page, int totalPages) {
    /** phoneMasked: 목록에서는 가운데를 가린 번호(010-****-5678)만 내보낸다. 전체 번호는 상세에서 본다 */
    public record Row(Long userId, String loginId, String displayName, String phoneMasked, Role role, LocalDateTime createdAt) {
        public Row(AppUser user) {
            this(user.getUserId(), user.getLoginId(), user.getDisplayName(), TextUtil.hidePhoneMiddle(user.getPhone()), user.getRole(), user.getCreatedAt());
        }
    }
}
