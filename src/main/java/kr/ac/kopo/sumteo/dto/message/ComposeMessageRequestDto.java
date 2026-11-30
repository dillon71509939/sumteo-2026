package kr.ac.kopo.sumteo.dto.message;

import jakarta.validation.constraints.*;

import kr.ac.kopo.sumteo.constant.*;

/** 안내문 미리보기 요청 (보내지 않고 문장만 만든다). audience 기본 ELDER, type 기본 FIRST */
public record ComposeMessageRequestDto(
        @NotNull Long caseId,
        RecipientType audience,
        NotificationType type
) {}
