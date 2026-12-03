package kr.ac.kopo.sumteo.dto.notification;

import kr.ac.kopo.sumteo.constant.*;

/** 한 번 보내 본 결과 */
public record RetryNotificationResponseDto(
        Long notificationId,
        Integer attemptNo,
        AttemptStatus status,
        String errorCode
) {}
