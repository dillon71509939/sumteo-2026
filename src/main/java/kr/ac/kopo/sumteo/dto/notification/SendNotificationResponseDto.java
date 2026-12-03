package kr.ac.kopo.sumteo.dto.notification;

/** created = 이번에 새로 만든 발송 건수. 이미 보낸 수신자는 다시 만들지 않으므로 0 일 수 있다 */
public record SendNotificationResponseDto(Long caseId, int created) {}
