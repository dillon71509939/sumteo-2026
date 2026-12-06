package kr.ac.kopo.sumteo.dto.elder;

import jakarta.validation.constraints.*;
import kr.ac.kopo.sumteo.constant.FamilyLabel;

/** 부모님 정보 수정 요청. 화면의 값을 전부 다시 보낸다 (lat·lng 를 비우면 집 위치를 지운다) */
public record UpdateElderRequestDto(
        @NotBlank @Pattern(regexp = FamilyLabel.ELDER_TITLES, message = FamilyLabel.ELDER_TITLE_MESSAGE) String displayName,
        @NotBlank @Pattern(regexp = "01[016789][- ]?\\d{3,4}[- ]?\\d{4}", message = "휴대전화 번호 형식이 아닙니다. 예: 010-1234-5678") String phone,
        @NotNull Long regionId,
        Double lat,
        Double lng
) {}
