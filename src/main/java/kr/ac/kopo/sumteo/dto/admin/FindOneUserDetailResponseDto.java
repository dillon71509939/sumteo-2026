package kr.ac.kopo.sumteo.dto.admin;

import kr.ac.kopo.sumteo.constant.LinkStatus;
import kr.ac.kopo.sumteo.domain.CareLink;
import kr.ac.kopo.sumteo.dto.user.FindOneUsersResponseDto;
import java.util.List;

public record FindOneUserDetailResponseDto(FindOneUsersResponseDto user, List<FamilyLink> links, boolean currentUser) {
    public record FamilyLink(String elderName, String relationship, String regionName, LinkStatus status) {
        public FamilyLink(CareLink link) {
            this(link.getElder().getDisplayName(), link.getRelationshipLabel(),
                    link.getElder().getRegion().getRegionName(), link.getStatus());
        }
    }
}
