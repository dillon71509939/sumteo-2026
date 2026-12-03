package kr.ac.kopo.sumteo.dto.notification;

import jakarta.validation.constraints.*;

public record SendNotificationRequestDto(@NotNull Long caseId) {}
