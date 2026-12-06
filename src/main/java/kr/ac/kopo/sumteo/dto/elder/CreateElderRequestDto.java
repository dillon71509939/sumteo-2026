package kr.ac.kopo.sumteo.dto.elder;

import jakarta.validation.constraints.*;
import kr.ac.kopo.sumteo.constant.FamilyLabel;

/** 부모님 등록 요청. phone 은 안내 문자를 받을 휴대전화. lat·lng 는 집 위치 — 둘 다 비우거나 둘 다 채운다 */
public record CreateElderRequestDto(
        @NotBlank @Pattern(regexp = FamilyLabel.ELDER_TITLES, message = FamilyLabel.ELDER_TITLE_MESSAGE) String displayName,
        @NotBlank @Pattern(regexp = "01[016789][- ]?\\d{3,4}[- ]?\\d{4}", message = "휴대전화 번호 형식이 아닙니다. 예: 010-1234-5678") String phone,
        @NotNull Long regionId,
        Double lat,
        Double lng,
        Boolean consentSms,
        @Pattern(regexp = FamilyLabel.RELATIONSHIPS, message = FamilyLabel.RELATIONSHIP_MESSAGE) String relationshipLabel
) {}
