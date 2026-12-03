package kr.ac.kopo.sumteo.scheduler;

import kr.ac.kopo.sumteo.client.PublicDataClient;
import kr.ac.kopo.sumteo.service.GuidanceFlowService;
import kr.ac.kopo.sumteo.service.RiskPollService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 서버가 스스로 도는 일. 화면에서 누르는 사람이 없어도 시간이 되면 실행된다 (API 명세서 37번 "scheduler 1분 주기").
 *   1분마다  ① 30분 미열람 2차 알림 (F12, 규칙 4)  ② 실패한 발송 재시도 (F10, 규칙 2)  ③ 유효 시간이 지난 안내 닫기
 *   N분마다  기상특보 · 대기질 조회 (F5) — 공공데이터포털 인증키가 설정돼 있을 때만
 * 여기서는 "언제"만 정하고, 무엇을 하는지는 Service 에 있다. @Scheduled 는 config/SchedulerConfig 가 켠다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GuidanceScheduler {

    private final GuidanceFlowService guidanceFlowService;
    private final RiskPollService riskPollService;
    private final PublicDataClient publicDataClient;

    @Value("${sumteo.public-data.poll-minutes}")
    private int pollMinutes;

    private int minutesSinceLastPoll = 0;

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
}
