package kr.ac.kopo.sumteo.dto.carelink;

import jakarta.validation.constraints.*;
import kr.ac.kopo.sumteo.constant.FamilyLabel;

/** 추가 보호자 연결 요청: 이미 등록된 부모님을 전화번호로 찾는다 */
public record CreateCareLinkRequestDto(
        @NotBlank @Pattern(regexp = "01[016789][- ]?\\d{3,4}[- ]?\\d{4}", message = "휴대전화 번호 형식이 아닙니다. 예: 010-1234-5678") String elderPhone,
        @Pattern(regexp = FamilyLabel.RELATIONSHIPS, message = FamilyLabel.RELATIONSHIP_MESSAGE) String relationshipLabel
) {}
