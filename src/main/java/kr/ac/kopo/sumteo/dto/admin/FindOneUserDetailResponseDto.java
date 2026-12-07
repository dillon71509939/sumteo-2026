package kr.ac.kopo.sumteo.dto.admin;

import kr.ac.kopo.sumteo.util.TextUtil;
import kr.ac.kopo.sumteo.constant.LinkStatus;
import kr.ac.kopo.sumteo.domain.CareLink;
import kr.ac.kopo.sumteo.dto.user.FindOneUsersResponseDto;
import java.util.List;

public record FindOneUserDetailResponseDto(FindOneUsersResponseDto user, List<FamilyLink> links, boolean currentUser) {
    /**
     * 연결된 부모님 한 분 (보기 전용 — 부모님 정보는 보호자가 자기 화면에서 고친다).
     * phoneMasked 가운데를 가린 번호 · consentSms 문자 수신 동의 · located 집 위치 등록 여부(좌표는 주지 않는다)
     * otherGuardians 이 보호자 말고 연결된 보호자 수 — 0 이면 이 계정을 지울 때 부모님도 함께 지워진다
     */
    public record FamilyLink(Long elderId, String elderName, String relationship, String regionName, LinkStatus status,
                             String phoneMasked, boolean consentSms, boolean located, long otherGuardians) {
        public FamilyLink(CareLink link, long otherGuardians) {
            this(link.getElder().getElderId(), link.getElder().getDisplayName(), link.getRelationshipLabel(),
                    link.getElder().getRegion().getRegionName(), link.getStatus(),
                    TextUtil.hidePhoneMiddle(link.getElder().getPhone()), Boolean.TRUE.equals(link.getElder().getConsentSms()),
                    link.getElder().hasLocation(), otherGuardians);
        }
    }
}
