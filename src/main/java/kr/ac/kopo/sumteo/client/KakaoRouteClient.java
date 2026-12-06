package kr.ac.kopo.sumteo.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

/**
 * 카카오 "도보 경로 조회" API (GET https://dapi.kakao.com/v2/routing/walk) — 실제 길을 따라 걸을 때의 거리와 시간.
 * 키(sumteo.kakao.rest-key = 카카오 개발자 사이트의 REST API 키)가 비어 있으면 꺼진 상태다.
 * 못 받았을 때(키 없음 · 시간 초과 · 길 없음 · 한도 초과)는 예외를 던지지 않고 빈 값을 돌려준다
 * → 화면은 직선거리로 어림한 시간을 대신 보여 준다. 안내 자체는 이 API 가 없어도 나간다.
 * ※ REST API 키는 서버에서만 쓴다. 화면에 내려가는 JavaScript 키(static/config.js)와 다른 키다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KakaoRouteClient {

    /** 걸어서 가는 길 1개: 거리(m) · 카카오가 계산한 시간(초) */
    public record Route(int distanceM, int seconds) {
    }

    private final ObjectMapper objectMapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    @Value("${sumteo.kakao.rest-key}")
    private String restKey;
    @Value("${sumteo.kakao.walk-url}")
    private String walkUrl;

    public boolean enabled() {
        return restKey != null && !restKey.isBlank();
    }

    /** 카카오는 x = 경도, y = 위도 순서로 받는다 */
    public Optional<Route> walk(double startLat, double startLng, double endLat, double endLng) {
        if (!enabled()) {
            return Optional.empty();
        }
        try {
            String url = walkUrl + "?start_x=" + startLng + "&start_y=" + startLat + "&end_x=" + endLng + "&end_y=" + endLat;
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(2))
                    .header("Authorization", "KakaoAK " + restKey.trim())
                    .GET().build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("카카오 도보 경로: HTTP {}", response.statusCode());   // 키 · 좌표는 로그에 남기지 않는다
                return Optional.empty();
            }
            JsonNode properties = objectMapper.readTree(response.body()).path("route").path("properties");
            int distance = properties.path("totalDistance").asInt(-1), seconds = properties.path("totalTime").asInt(-1);
            return distance < 0 || seconds < 0 ? Optional.empty() : Optional.of(new Route(distance, seconds));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            log.warn("카카오 도보 경로를 받지 못함: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
