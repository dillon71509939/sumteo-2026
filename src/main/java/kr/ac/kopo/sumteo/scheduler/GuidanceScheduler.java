package kr.ac.kopo.sumteo.scheduler;

import kr.ac.kopo.sumteo.client.PublicDataClient;
import kr.ac.kopo.sumteo.service.GuidanceFlowService;
import kr.ac.kopo.sumteo.service.RiskPollService;
import kr.ac.kopo.sumteo.dto.source.FetchSourceResponseDto;
import kr.ac.kopo.sumteo.dto.shelter.RefreshScheduleResponseDto;
import kr.ac.kopo.sumteo.service.RegionService;
import kr.ac.kopo.sumteo.service.RemarkRefreshService;
import kr.ac.kopo.sumteo.service.ShelterService;
import kr.ac.kopo.sumteo.service.SourceImportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.List;

/**
 * 서버가 스스로 도는 일. 화면에서 누르는 사람이 없어도 시간이 되면 실행된다 (API 명세서 37번 "scheduler 1분 주기").
 *   1분마다  ① 미열람 2차 알림 (F12, 규칙 4. 기본 30분, 설정 escalate-minutes)  ② 실패한 발송 재시도 (F10, 규칙 2)  ③ 유효 시간이 지난 안내 닫기
 *   N분마다  기상특보 · 대기질 조회 (F5) — 공공데이터포털 인증키가 설정돼 있을 때만
 *   하루 한 번 무더위쉼터 · 한파쉼터 자료 받기 (F1~F4) — 관리자가 누르는 "받기"와 같은 일을 정해진 시각에 한다.
 *              받은 뒤에는 전에 못 읽은 비고를 다시 읽는다 (RemarkRefreshService)
 * 여기서는 "언제"만 정하고, 무엇을 하는지는 Service 에 있다. @Scheduled 는 config/SchedulerConfig 가 켠다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GuidanceScheduler {

    private final GuidanceFlowService guidanceFlowService;
    private final RiskPollService riskPollService;
    private final PublicDataClient publicDataClient;
    private final SourceImportService sourceImportService;
    private final RemarkRefreshService remarkRefreshService;
    private final ShelterService shelterService;
    private final RegionService regionService;

    @Value("${sumteo.llm.remark-retry-limit}")
    private int remarkRetryLimit;

    @Value("${sumteo.public-data.poll-minutes}")
    private int pollMinutes;

    private int minutesSinceLastPoll = 0;

    /**
     * 서버가 켜졌을 때 한 번: 이미 돌고 있는 DB 의 기준 데이터를 지금 코드에 맞춘다 (시드는 DB 를 처음 만들 때만 돌기 때문).
     *   · 시군구 코드를 2026년 7월 개편 뒤 값으로 (이슈 #4)
     *   · 실제 공공 자료가 들어와 있으면 시연용 샘플 쉼터를 내린다
     * 둘 다 이미 맞으면 아무것도 하지 않는다. 실패해도 서버는 그대로 켜진다.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void alignReferenceData() {
        try {
            int codes = regionService.alignRegionCodes();
            int samples = shelterService.retireSamples();
            if (codes > 0 || samples > 0) {
                log.info("[기준 데이터 맞춤] 시군구 코드 {}곳 · 내린 샘플 쉼터 {}곳", codes, samples);
            }
        } catch (RuntimeException e) {
            log.error("[기준 데이터 맞춤 실패]", e);
        }
    }

    /** 서버를 켜고 30초 뒤부터 1분마다 */
    @Scheduled(initialDelay = 30, fixedRate = 60, timeUnit = TimeUnit.SECONDS)
    public void everyMinute() {
        try {
            int escalated = guidanceFlowService.escalateUnopened();
            int stuck = guidanceFlowService.closeStuckSending();
            int retried = guidanceFlowService.retryFailed();
            int expired = guidanceFlowService.expireCases();
            if (escalated + stuck + retried + expired > 0) {
                log.info("[1분 작업] 2차 알림 {}건 · 결과 불명 정리 {}건 · 재시도 {}건 · 만료 종료 {}건", escalated, stuck, retried, expired);
            }
        } catch (RuntimeException e) {
            log.error("[1분 작업 실패]", e);   // 한 번 실패해도 다음 1분에 다시 돈다
        }
    }

    /** 1분마다 깨어나서, 설정한 주기(poll-minutes)가 됐을 때만 공공 API 를 부른다. 0 이면 부르지 않는다 */
    @Scheduled(initialDelay = 60, fixedRate = 60, timeUnit = TimeUnit.SECONDS)
    public void pollPublicData() {
        if (pollMinutes <= 0 || !publicDataClient.enabled()) {
            return;
        }
        if (++minutesSinceLastPoll < pollMinutes) {
            return;
        }
        minutesSinceLastPoll = 0;
        try {
            int warnings = riskPollService.pollWeatherWarnings();
            int air = riskPollService.pollAirQuality();
            if (warnings + air > 0) {
                log.info("[공공 API 조회] 특보 {}건 · 대기질 {}건 반영", warnings, air);
            }
        } catch (RuntimeException e) {
            log.error("[공공 API 조회 실패]", e);
        }
    }

    /**
     * 정해진 시각(설정 shelter-cron, 기본 매일 04:30)에 쉼터 자료를 받는다.
     * 쉼터 목록은 자주 바뀌지 않아 하루 한 번이면 충분하고, 전국 자료를 넘겨 받는 무거운 일이라 사람이 적은 새벽에 한다.
     * 인증키가 없거나 공공 API 가 답하지 않으면 그 종류만 건너뛰고 다음 날 다시 한다 (서버는 멈추지 않는다).
     */
    @Scheduled(cron = "${sumteo.public-data.shelter-cron}", zone = "Asia/Seoul")
    public void collectShelters() {
        for (String dataset : List.of("heat", "cold")) {
            try {
                FetchSourceResponseDto result = sourceImportService.fetchPublicAutomatically(dataset);
                log.info("[쉼터 자동 수집] {} — 인천 {}건 · 정상 {} · 확인필요 {} · 격리 {} · 변동 없음 {}", dataset, result.fetched(),
                        result.summary().ok(), result.summary().review(), result.summary().rejected(), result.summary().unchanged());
            } catch (RuntimeException e) {
                log.warn("[쉼터 자동 수집 건너뜀] {} — {}", dataset, e.getMessage());
            }
        }
        shelterService.retireSamples();   // 실제 자료가 들어왔으면 시연용 샘플 쉼터는 내린다
        // 수집 뒤: 전에 못 읽은 비고를 조금씩 다시 읽는다 (LLM② 는 하루 remark-retry-limit 번까지만)
        try {
            RefreshScheduleResponseDto r = remarkRefreshService.refresh(remarkRetryLimit);
            log.info("[비고 다시 읽기] 대상 {}곳 — 규칙 {} · LLM {} · 시각 못 읽음 {} · 통째로 쉼 {} · 쉬는 요일 표시 {} (LLM 호출 {}번)", r.checked(), r.byRule(), r.byLlm(), r.waiting(), r.held(), r.closedDays(), r.llmCalls());
        } catch (RuntimeException e) {
            log.warn("[비고 다시 읽기 건너뜀] {}", e.getMessage());
        }
    }
}
