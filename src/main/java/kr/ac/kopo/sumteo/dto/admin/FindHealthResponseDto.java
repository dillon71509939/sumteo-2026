package kr.ac.kopo.sumteo.dto.admin;

/**
 * 서버 상태 한눈에: 시연 모드인가, LLM·공공 API 가 켜져 있는가.
 * escalateMinutes = 부모님이 문자를 열지 않을 때 보호자에게 2차 알림을 보내기까지의 분(설정값). 화면이 "30분"을 직접 적지 않고 이 값을 쓴다.
 */
public record FindHealthResponseDto(boolean ok, boolean demo, boolean llm, boolean publicData, String time, int escalateMinutes) {}
