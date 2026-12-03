package kr.ac.kopo.sumteo.constant;

/** 발송 작업 상태 (규칙 2). UNKNOWN 은 결과를 확인하기 전까지 다시 보내지 않는다 */
public enum DeliveryStatus {
    PENDING, SENDING, SENT, FAILED, UNKNOWN, CANCELLED
}
