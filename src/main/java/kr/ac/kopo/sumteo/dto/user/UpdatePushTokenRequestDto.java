package kr.ac.kopo.sumteo.dto.user;

import jakarta.validation.constraints.*;

/** 앱 알림(FCM) 기기 토큰. 비워 보내면 등록을 지운다 */
public record UpdatePushTokenRequestDto(@Size(max = 255) String pushToken) {}
