package kr.ac.kopo.sumteo.dto.admin;

/**
 * 계정 삭제 결과.
 * deletedElders = 이 보호자만 모시던 부모님 수 (안내 · 추천 · 발송 기록과 함께 지워졌다)
 * keptElders    = 다른 보호자가 있어 남긴 부모님 수 (이 보호자와의 연결만 지웠다)
 */
public record DeleteUserResponseDto(Long userId, int deletedElders, int keptElders) {
}
