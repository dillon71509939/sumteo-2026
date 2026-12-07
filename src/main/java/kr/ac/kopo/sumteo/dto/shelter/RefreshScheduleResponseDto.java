package kr.ac.kopo.sumteo.dto.shelter;

/**
 * 비고 다시 읽기 결과.
 *   checked  살펴본 쉼터 수 (비고에 "특보 시 연장" 같은 말이나 휴관·미운영이 적힌 곳)
 *   byRule   규칙으로 읽어 시간표를 고친 곳
 *   byLlm    LLM② 의 답(새로 물었거나 전에 읽어 둔 답)으로 채운 곳
 *   waiting  아직 못 읽은 곳 (이번 상한을 넘었거나, LLM 이 꺼져 있거나, 읽지 못하는 문장)
 *   llmCalls 이번에 LLM② 를 실제로 부른 횟수
 *   held     비고에 휴관·미운영이 적혀 있는데 어느 날인지 알 수 없어, 이번에 바로 추천에서 내린 곳
 *   closedDays 쉬는 요일을 읽어 "그 날만 닫힘"으로 맞춘 곳
 */
public record RefreshScheduleResponseDto(int checked, int byRule, int byLlm, int waiting, int llmCalls, int held, int closedDays) {
}
