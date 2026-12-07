package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.dto.shelter.RefreshScheduleResponseDto;
import kr.ac.kopo.sumteo.repository.ShelterRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 이미 들어와 있는 쉼터의 비고를 다시 읽는다 (이슈 #3).
 * 수집은 내용이 바뀐 줄만 다시 읽으므로, 그때 못 읽은 비고(LLM 의 분당 호출 한도에 걸린 경우 등)는 그대로 남는다. 이 일을 하루 한 번 돌려 채운다.
 *   휴관·미운영이 적힌 곳  쉬는 요일을 읽었으면 그 날만 닫힌 것으로, 못 읽었으면 운영시간을 "확인 필요"로 내려 바로 추천에서 뺀다
 *   규칙으로 읽히는 문장  전부 다시 읽는다 (LLM 을 부르지 않으니 횟수 제한이 없다)
 *   규칙이 못 읽는 문장   LLM② 를 llmLimit 번까지만 부른다. 같은 문장은 한 번만 묻고, 전에 읽어 둔 답은 다시 쓴다
 *
 * ★ 클래스에 @Transactional 이 없다. 쉼터 한 곳 = 트랜잭션 하나(ShelterService.refreshExtension)로 끊어,
 *   LLM 답을 기다리는 동안 긴 트랜잭션 하나가 열려 있지 않게 한다.
 */
@Service
@RequiredArgsConstructor
public class RemarkRefreshService {

    private final ShelterRepository shelterRepository;
    private final ShelterService shelterService;

    @Value("${sumteo.llm.remark-gap-ms}")
    private long remarkGapMs;

    public RefreshScheduleResponseDto refresh(int llmLimit) {
        LlmService.Quota quota = new LlmService.Quota(llmLimit, remarkGapMs);
        int checked = 0, byRule = 0, byLlm = 0, waiting = 0, held = 0, closedDays = 0;
        for (Long shelterId : shelterRepository.findActiveIds()) {
            ShelterService.Refreshed result;
            try {
                result = shelterService.refreshExtension(shelterId, quota);
            } catch (RuntimeException e) {
                result = ShelterService.Refreshed.WAITING;   // 한 곳이 실패해도 나머지는 계속한다
            }
            switch (result) {
                case NO_REMARK -> { }
                case SAME -> checked++;
                case HELD -> { checked++; held++; }
                case CLOSED_DAYS -> { checked++; closedDays++; }
                case BY_RULE -> { checked++; byRule++; }
                case BY_LLM -> { checked++; byLlm++; }
                case WAITING -> { checked++; waiting++; }
            }
        }
        return new RefreshScheduleResponseDto(checked, byRule, byLlm, waiting, quota.getCalls(), held, closedDays);
    }
}
