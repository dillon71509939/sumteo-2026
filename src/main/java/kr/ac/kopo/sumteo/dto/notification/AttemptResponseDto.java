package kr.ac.kopo.sumteo.dto.notification;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.NotificationAttempt;
import lombok.Getter;

import java.time.LocalDateTime;

/** 발송 시도 한 번 */
@Getter
public class AttemptResponseDto {
    private final Integer attemptNo;
    private final AttemptStatus statusCode;
    private final String providerMessageId;
    private final String errorCode;
    private final LocalDateTime startedAt;
    private final LocalDateTime finishedAt;

    public AttemptResponseDto(NotificationAttempt attempt) {
        this.attemptNo = attempt.getAttemptNo();
        this.statusCode = attempt.getStatus();
        this.providerMessageId = attempt.getProviderMessageId();
        this.errorCode = attempt.getErrorCode();
        this.startedAt = attempt.getStartedAt();
        this.finishedAt = attempt.getFinishedAt();
    }
}
