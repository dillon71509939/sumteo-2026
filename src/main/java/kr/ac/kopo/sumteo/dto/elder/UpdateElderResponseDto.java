package kr.ac.kopo.sumteo.dto.elder;

/** regionChanged = true 면 진행 중이던 안내가 종료되었다는 뜻 */
public record UpdateElderResponseDto(Long elderId, boolean regionChanged) {}
