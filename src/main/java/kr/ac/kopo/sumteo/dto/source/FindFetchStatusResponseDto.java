package kr.ac.kopo.sumteo.dto.source;

import java.time.LocalDateTime;

/**
 * 쉼터 공공 API 수집 현황.
 * schedule = 자동 수집 시각(설정 sumteo.public-data.shelter-cron, "-" 이면 자동 수집을 끈 것).
 * heat · cold = 무더위쉼터 · 한파쉼터를 마지막으로 받은 결과. 서버를 켠 뒤 아직 받은 적이 없으면 null (메모리에만 기억한다)
 * heatStoredAt · coldStoredAt = DB 에 그 원문이 마지막으로 저장된 때 — 서버를 다시 켜도 남는다. 한 번도 없으면 null
 */
public record FindFetchStatusResponseDto(String schedule, Last heat, Last cold, LocalDateTime heatStoredAt, LocalDateTime coldStoredAt) {

    /** automatic = true 면 스케줄러가, false 면 관리자가 버튼으로 받은 것 */
    public record Last(LocalDateTime at, boolean automatic, int fetched, int ok, int review, int rejected, int unchanged) {
    }
}
