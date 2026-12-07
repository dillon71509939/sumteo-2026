package kr.ac.kopo.sumteo.dto.recommendation;

/**
 * 부모님 댁 근처에 "특보가 나면 안내할 수 있는 쉼터"가 평소에 얼마나 있는가 — 특보가 없는 날에도 보호자가 미리 본다.
 * located = 집 위치가 등록돼 있는가 (없으면 heat · cold 는 null) · radiusM = 걸어갈 수 있다고 보는 거리
 * 지금 열려 있는지는 따지지 않는다 (그건 특보가 난 시각에 추천이 판정한다). 추천 기록을 남기지도 않는다.
 */
public record FindCoverageResponseDto(boolean located, int radiusM, Kind heat, Kind cold) {

    /**
     * 한 종류(무더위쉼터 / 한파쉼터)의 요약.
     * direct      = 바로 추천할 수 있는 곳 (누구나 이용 + 운영시간을 앎)
     * conditional = 바로 추천할 곳이 없을 때만 조건부로 안내하는 곳 (운영시간을 모르거나 회원제 경로당)
     * nearestName · nearestDistanceM = 가장 가까운 곳 (direct 가 있으면 그중에서, 없으면 conditional 중에서. 둘 다 없으면 null)
     */
    public record Kind(int direct, int conditional, String nearestName, Integer nearestDistanceM) {
    }
}
