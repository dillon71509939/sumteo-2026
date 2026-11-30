package kr.ac.kopo.sumteo.dto.admin;

/** 서버 상태 한눈에: 시연 모드인가, LLM·공공 API 가 켜져 있는가 */
public record FindHealthResponseDto(boolean ok, boolean demo, boolean llm, boolean publicData, String time) {}
