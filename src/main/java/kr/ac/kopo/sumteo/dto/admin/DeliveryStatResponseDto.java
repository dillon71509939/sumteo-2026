package kr.ac.kopo.sumteo.dto.admin;

/** successRatePct = 발송 성공률(%) = 보냄 / (보냄 + 실패 + 결과 불명). 결과가 난 발송이 없으면 null */
public record DeliveryStatResponseDto(long total, long sent, long failed, long unknown, long cancelled, long pending,
                                      long escalationCount, Double successRatePct) {}
