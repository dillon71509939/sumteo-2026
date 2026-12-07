package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.client.KakaoRouteClient;
import kr.ac.kopo.sumteo.constant.DecisionCode;
import kr.ac.kopo.sumteo.dto.recommendation.CandidateResponseDto;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 추천된 쉼터까지 "걸어서 몇 분"을 실제 길 기준으로 채운다 (카카오 도보 경로 API).
 *
 * 시간은 두 가지를 계산해 더 긴 쪽(보수적인 값)을 쓴다.
 *   ① 카카오가 계산한 시간            ② 카카오가 준 길 거리 ÷ 어르신 걸음(분속 48m = 초속 0.8m)
 * 못 받으면(키 없음 · 실패 · 하루 한도) 아무것도 채우지 않는다 → 화면이 직선거리로 어림한 값을 보여 준다.
 *
 * ★ 이 클래스에는 @Transactional 이 없다. 바깥 서버를 부르는 동안 DB 연결을 잡고 있지 않으려고,
 *   컨트롤러가 서비스(트랜잭션)에서 응답을 받은 "다음에" fill() 을 부른다. DB 는 읽지 않는다.
 *
 * 출발 좌표: recommendation_run 에는 소수 3자리로 줄인 좌표만 남기므로(규칙 9), 추천을 돌린 순간의 정확한 좌표를
 *   메모리에만 잠깐 기억한다(remember). 서버를 다시 켜면 사라지고, 그때는 부르는 쪽이 넘긴 대체 좌표(등록된 집 위치 등)로 다시 묻는다.
 *   대체 좌표도 없으면 어림값으로 돌아간다. 좌표를 DB 나 로그에 더 남기지 않는다.
 * 하루 한도: 카카오 무료 한도가 하루 1,000건이라 daily-limit(기본 900)까지만 부른다. 같은 추천 · 같은 쉼터는 한 번만 부른다(캐시).
 */
@Service
@RequiredArgsConstructor
public class WalkRouteService {

    private static final int ELDER_M_PER_MIN = 48;
    private static final int KEEP = 2000;

    /** 길 따라 거리(m) · 걸어서 몇 분(보수적인 값) */
    public record Walk(int distanceM, int minutes) {
    }

    private final KakaoRouteClient kakaoRouteClient;

    @Value("${sumteo.kakao.walk-daily-limit}")
    private int dailyLimit;

    private final Map<Long, double[]> starts = Collections.synchronizedMap(lru());      // 추천 번호 → 출발 [위도, 경도]
    private final Map<String, Walk> walks = Collections.synchronizedMap(lru());         // "추천 번호:쉼터 번호" → 결과
    private final Map<String, Walk> placeWalks = Collections.synchronizedMap(lru());    // "출발 좌표:쉼터 번호" → 결과 (추천을 돌리기 전에 미리 받아 둔 것)

    /** 미리 길을 물어볼 쉼터 한 곳 */
    public record Target(Long shelterId, double lat, double lng) {
    }

    private static String placeKey(double lat, double lng, Long shelterId) {
        return String.format("%.5f,%.5f:%d", lat, lng, shelterId);
    }

    /**
     * 추천을 돌리기 "전에" 출발 위치에서 가까운 쉼터들까지의 길을 미리 받아 둔다 (메모리에만).
     * 추천(RecommendationService.run)은 트랜잭션 안이라 바깥 API 를 부르지 않고, 여기서 받아 둔 값만 본다(known).
     * 그래서 이 메서드는 트랜잭션 밖(GuidanceFlowService · Controller)에서 부른다. 못 받은 곳은 그냥 비워 둔다.
     */
    public void warm(double lat, double lng, List<Target> targets) {
        if (!kakaoRouteClient.enabled()) {
            return;
        }
        for (Target target : targets) {
            String key = placeKey(lat, lng, target.shelterId());
            if (placeWalks.containsKey(key) || !allowOneMore()) {
                continue;
            }
            kakaoRouteClient.walk(lat, lng, target.lat(), target.lng()).ifPresent(route -> placeWalks.put(key, conservative(route)));
        }
    }

    /** 미리 받아 둔 길 (없으면 빈 값). 바깥 API 를 부르지 않는다 */
    public Optional<Walk> known(double lat, double lng, Long shelterId) {
        return Optional.ofNullable(placeWalks.get(placeKey(lat, lng, shelterId)));
    }
    private LocalDate countedDay = LocalDate.now();
    private int calledToday = 0;

    private static <K, V> Map<K, V> lru() {
        return new LinkedHashMap<>(256, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > KEEP;
            }
        };
    }

    /** 추천을 돌린 순간의 출발 좌표를 기억해 둔다 (RecommendationService.run 이 부른다) */
    public void remember(Long runId, double lat, double lng) {
        if (kakaoRouteClient.enabled()) {
            starts.put(runId, new double[]{lat, lng});
        }
    }

    /**
     * 출발 좌표를 잊었을 때만(서버를 다시 켠 뒤) 대신 쓸 좌표를 넣어 둔다. 이미 기억하고 있으면 건드리지 않는다.
     * 집 위치 기준 추천이면 등록된 집 위치를 넣는다 → 부모님 화면과 보호자 · 관리자의 안내 상세가 같은 출발점으로 계산한다.
     */
    public void rememberIfAbsent(Long runId, double lat, double lng) {
        if (kakaoRouteClient.enabled()) {
            starts.putIfAbsent(runId, new double[]{lat, lng});
        }
    }

    /** 추천된 곳(SELECTED)에 길 거리 · 걸어서 몇 분을 채운다. 채우지 못한 곳은 그대로 둔다 */
    public <T extends List<CandidateResponseDto>> T fill(T candidates) {
        return fill(candidates, null, null);
    }

    /**
     * @param fallbackLat · fallbackLng 출발 좌표를 잊었을 때(서버를 다시 켠 뒤 옛 안내를 열 때) 대신 쓸 좌표.
     *        부모님 화면은 등록된 집 위치, 추천 조회는 기록에 남은 좌표(소수 3자리 = 수십 m 오차)를 넘긴다. 없으면 null
     */
    public <T extends List<CandidateResponseDto>> T fill(T candidates, Number fallbackLat, Number fallbackLng) {
        if (!kakaoRouteClient.enabled()) {
            return candidates;
        }
        if (fallbackLat != null && fallbackLng != null) {
            for (CandidateResponseDto c : candidates) {
                if (c.getRunId() != null) {
                    starts.putIfAbsent(c.getRunId(), new double[]{fallbackLat.doubleValue(), fallbackLng.doubleValue()});
                }
            }
        }
        for (CandidateResponseDto c : candidates) {
            if (c.getDecisionCode() != DecisionCode.SELECTED || c.getRunId() == null) {
                continue;
            }
            walkOf(c.getRunId(), c.getShelterId(), c.getLatitude().doubleValue(), c.getLongitude().doubleValue())
                    .ifPresent(walk -> c.applyWalk(walk.distanceM(), walk.minutes()));
        }
        return candidates;
    }

    /**
     * 추천 1회(runId)의 출발 위치에서 쉼터 1곳까지. 같은 추천 · 같은 쉼터는 한 번만 묻는다.
     * 못 받으면(키 없음 · 출발 좌표를 잊음 · 실패 · 하루 한도) 빈 값 — 부르는 쪽은 직선거리로 돌아간다.
     */
    public Optional<Walk> walkOf(Long runId, Long shelterId, double shelterLat, double shelterLng) {
        if (!kakaoRouteClient.enabled() || runId == null) {
            return Optional.empty();
        }
        String key = runId + ":" + shelterId;
        Walk walk = walks.get(key);
        if (walk == null) {
            double[] start = starts.get(runId);
            if (start == null) {
                return Optional.empty();
            }
            walk = placeWalks.get(placeKey(start[0], start[1], shelterId));   // 추천 전에 미리 받아 둔 값이 있으면 다시 묻지 않는다
            if (walk == null) {
                if (!allowOneMore()) {
                    return Optional.empty();
                }
                Optional<KakaoRouteClient.Route> route = kakaoRouteClient.walk(start[0], start[1], shelterLat, shelterLng);
                if (route.isEmpty()) {
                    return Optional.empty();
                }
                walk = conservative(route.get());
            }
            walks.put(key, walk);
        }
        return Optional.of(walk);
    }

    /** 카카오 시간과 어르신 걸음 시간 가운데 더 긴 쪽 (분, 올림). 최소 1분 */
    private static Walk conservative(KakaoRouteClient.Route route) {
        int byKakao = (int) Math.ceil(route.seconds() / 60.0);
        int byElder = (int) Math.ceil(route.distanceM() / (double) ELDER_M_PER_MIN);
        return new Walk(route.distanceM(), Math.max(1, Math.max(byKakao, byElder)));
    }

    private synchronized boolean allowOneMore() {
        LocalDate today = LocalDate.now();
        if (!today.equals(countedDay)) {
            countedDay = today;
            calledToday = 0;
        }
        if (calledToday >= dailyLimit) {
            return false;
        }
        calledToday++;
        return true;
    }
}
