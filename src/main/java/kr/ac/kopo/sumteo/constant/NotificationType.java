package kr.ac.kopo.sumteo.constant;

/** 알림 종류. FIRST 1차 안내 / ESCALATION 미열람 2차(기본 30분, 설정 escalate-minutes) / LIFTED 해제 안내 */
public enum NotificationType {
    FIRST, ESCALATION, LIFTED
}
