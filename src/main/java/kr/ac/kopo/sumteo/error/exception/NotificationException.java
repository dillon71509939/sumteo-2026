package kr.ac.kopo.sumteo.error.exception;

import kr.ac.kopo.sumteo.error.ErrorCode;

/** 발송(notification_delivery) 에서 던지는 예외 */
public class NotificationException extends BaseAppException {
    public NotificationException(ErrorCode code) { super(code); }
    public NotificationException(ErrorCode code, String detail) { super(code, detail); }
}
