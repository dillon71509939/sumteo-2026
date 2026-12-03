package kr.ac.kopo.sumteo.dto.admin;

/** openRatePct = 열람률(%) = 열람한 안내 / 문자가 접수된 안내. 접수된 안내가 없으면 null */
public record CaseStatResponseDto(long total, long sent, long opened, long escalated, long closed,
                                  long openedAny, long sentAny, Double openRatePct) {}
