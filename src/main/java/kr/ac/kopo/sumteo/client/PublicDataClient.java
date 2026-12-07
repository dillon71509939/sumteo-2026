package kr.ac.kopo.sumteo.client;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.SourceException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 공공 API 5종 호출 (API 명세서 15~19번).
 *   공공데이터포털(data.go.kr):            15000415 기상특보 · 15073861 에어코리아 · 15012690 특일(공휴일)   — 인증키 하나를 같이 쓴다
 *   재난안전데이터공유플랫폼(safetydata.go.kr): DSSP-IF-10942 무더위쉼터 · DSSP-IF-10804 한파쉼터            — 인증키가 API 마다 따로다
 * 응답 JSON 안의 항목 목록을 "열 이름 → 값" Map 목록으로 돌려준다. 열 이름은 데이터셋마다 달라서 그대로 넘기고,
 * 표준 이름으로 바꾸는 것은 수집 서비스(F2)가 한다.
 * 인증키(sumteo.public-data.service-key)가 비어 있으면 꺼진 상태다.
 * 받지 못했거나 포털이 오류를 돌려주면 SourceException(PUBLIC_DATA_UNAVAILABLE)을 던진다 — "0건 받음"으로 조용히 넘어가지 않는다.
 * 기상특보 · 대기질 · 무더위쉼터 · 한파쉼터는 실제 인증키로 받아 확인했다. 특일(공휴일)은 호출이 실패하는 원인을 찾지 못해,
 * 실패하면 설정 파일의 공휴일 목록만 쓴다 (HolidayService).
 */
@Component
@RequiredArgsConstructor
public class PublicDataClient {

    /** 받은 원문(rawJson)과 그 안의 항목 목록(items) */
    public record Fetched(String rawJson, List<Map<String, Object>> items) {
    }

    /** 정상으로 보는 결과 코드: 00 정상 · 03 자료 없음 (발효 중인 특보가 없을 때 등) */
    private static final Set<String> OK_CODES = Set.of("00", "0", "03", "3");
    /** 오류가 XML 로 올 때 이유가 적힌 칸. 자세한 이유(returnAuthMsg)가 있으면 그것을, 없으면 errMsg · resultMsg 를 쓴다 */
    private static final Pattern XML_DETAIL = Pattern.compile("<returnAuthMsg>([^<]*)<");
    private static final Pattern XML_BRIEF = Pattern.compile("<(?:errMsg|resultMsg)>([^<]*)<");

    private final ObjectMapper objectMapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Value("${sumteo.public-data.service-key}")
    private String serviceKey;
    @Value("${sumteo.public-data.safety-heat-key}")
    private String safetyHeatKey;
    @Value("${sumteo.public-data.safety-cold-key}")
    private String safetyColdKey;
    @Value("${sumteo.public-data.heat-url}")
    private String heatUrl;
    @Value("${sumteo.public-data.cold-url}")
    private String coldUrl;
    @Value("${sumteo.public-data.kma-url}")
    private String kmaUrl;
    @Value("${sumteo.public-data.kma-stn-id}")
    private String kmaStnId;
    @Value("${sumteo.public-data.air-url}")
    private String airUrl;
    @Value("${sumteo.public-data.holiday-url}")
    private String holidayUrl;

    public boolean enabled() {
        return serviceKey != null && !serviceKey.isBlank();
    }

    /** 15. 무더위쉼터 (전국. 지역으로 거르는 요청 변수가 없어 받은 뒤 SourceImportService 가 인천만 고른다) */
    public Fetched heatShelters(int page, int rows) {
        return get(heatUrl, safetyHeatKey, Map.of("returnType", "json", "pageNo", String.valueOf(page), "numOfRows", String.valueOf(rows)));
    }

    /** 16. 한파쉼터 (전국) */
    public Fetched coldShelters(int page, int rows) {
        return get(coldUrl, safetyColdKey, Map.of("returnType", "json", "pageNo", String.valueOf(page), "numOfRows", String.valueOf(rows)));
    }

    /** 17. 기상특보. stnId 109 = 수도권(인천 포함) */
    public Fetched weatherWarnings() {
        return get(kmaUrl, serviceKey, Map.of("pageNo", "1", "numOfRows", "50", "dataType", "JSON", "stnId", kmaStnId));
    }

    /** 18. 에어코리아 측정소별 실시간. pm10Grade·pm25Grade: 1 좋음 2 보통 3 나쁨 4 매우나쁨 */
    public Fetched airQuality(String stationName) {
        return get(airUrl, serviceKey, Map.of("stationName", stationName, "dataTerm", "DAILY", "pageNo", "1", "numOfRows", "1", "returnType", "json", "ver", "1.3"));
    }

    /** 19. 특일 정보: 그 달의 공휴일 날짜 */
    public Set<LocalDate> holidays(int year, int month) {
        Fetched fetched = get(holidayUrl, serviceKey, Map.of("solYear", String.valueOf(year), "solMonth", String.format("%02d", month), "_type", "json", "numOfRows", "50"));
        Set<LocalDate> days = new HashSet<>();
        for (Map<String, Object> item : fetched.items()) {
            Object date = item.get("locdate");
            if (date != null && "Y".equals(String.valueOf(item.getOrDefault("isHoliday", "Y")))) {
                String s = String.valueOf(date);   // yyyyMMdd
                days.add(LocalDate.of(Integer.parseInt(s.substring(0, 4)), Integer.parseInt(s.substring(4, 6)), Integer.parseInt(s.substring(6, 8))));
            }
        }
        return days;
    }

    /** 로그에 남길 실패 이유. 우리 예외면 포털이 준 이유(detail)를, 아니면 예외 이름과 메시지를 돌려준다 */
    public static String reasonOf(RuntimeException e) {
        return e instanceof SourceException source && source.getDetail() != null ? source.getDetail() : e.toString();
    }

    /** @param rawKey 이 API 에 쓸 인증키 (포털 3종은 service-key, 쉼터 2종은 각자의 키) */
    private Fetched get(String url, String rawKey, Map<String, String> params) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new SourceException(ErrorCode.PUBLIC_DATA_UNAVAILABLE, "이 API 의 인증키가 설정되지 않았습니다 (.env 의 DATA_GO_KR_KEY · SAFETY_HEAT_KEY · SAFETY_COLD_KEY)");
        }
        // 포털이 주는 인증키는 두 가지다. 인코딩된 키(% 가 들어 있다)는 그대로 쓰고, 아닌 키(+ / = 가 들어 있다)는 여기서 주소용으로 바꾼다
        String key = rawKey.contains("%") ? rawKey : URLEncoder.encode(rawKey.trim(), StandardCharsets.UTF_8);
        StringBuilder address = new StringBuilder(url).append(url.contains("?") ? "&" : "?").append("serviceKey=").append(key);
        params.forEach((k, v) -> address.append('&').append(k).append('=').append(URLEncoder.encode(v, StandardCharsets.UTF_8)));
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(address.toString())).timeout(Duration.ofSeconds(15)).GET().build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new SourceException(ErrorCode.PUBLIC_DATA_UNAVAILABLE, "HTTP " + response.statusCode());
            }
            String failure = failureOf(response.body());
            if (failure != null) {
                throw new SourceException(ErrorCode.PUBLIC_DATA_UNAVAILABLE, failure);
            }
            return new Fetched(response.body(), extractItems(response.body()));
        } catch (java.io.IOException e) {
            throw new SourceException(ErrorCode.PUBLIC_DATA_UNAVAILABLE, e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SourceException(ErrorCode.PUBLIC_DATA_UNAVAILABLE, "중단됨");
        }
    }

    /**
     * 공공데이터포털은 인증키 오류 · 호출 한도 초과 같은 실패도 HTTP 200 으로 돌려준다. 본문을 보고 실패를 가려낸다.
     *   - XML 로 온 응답 (JSON 을 달라고 했는데 XML 이면 오류 안내문이다. 예: SERVICE_KEY_IS_NOT_REGISTERED_ERROR)
     *   - JSON 의 결과 코드(resultCode)가 정상(00) · 자료 없음(03)이 아닌 응답.
     *     결과 코드는 포털은 response.header 에, 재난안전데이터공유플랫폼은 맨 위 header 에 들어 있다
     * @return 실패 이유. 정상이면 null
     */
    String failureOf(String body) {
        String text = body == null ? "" : body.trim();
        if (text.startsWith("<")) {
            Matcher detail = XML_DETAIL.matcher(text), brief = XML_BRIEF.matcher(text);
            String reason = detail.find() ? detail.group(1) : brief.find() ? brief.group(1) : text.substring(0, Math.min(100, text.length()));
            return "포털 오류 응답: " + reason;
        }
        try {
            JsonNode root = objectMapper.readTree(text);
            JsonNode header = root.has("response") ? root.path("response").path("header") : root.path("header");
            String code = header.path("resultCode").asText("00");   // 결과 코드 칸이 없는 데이터셋은 정상으로 본다
            return OK_CODES.contains(code) ? null : "포털 결과 코드 " + code + " " + header.path("resultMsg").asText("");
        } catch (Exception e) {
            return "포털 응답이 JSON 이 아닙니다";
        }
    }

    /** 응답 JSON 어느 깊이에 있든 "첫 번째 객체 목록"을 찾는다 (response.body.items.item / data / items … 데이터셋마다 위치가 다르다) */
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> extractItems(String json) {
        Object root;
        try {
            root = objectMapper.readValue(json, new TypeReference<Object>() {
            });
        } catch (Exception e) {
            return List.of();   // JSON 이 아님 (오류 XML 등)
        }
        Deque<Object> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            Object node = queue.poll();
            if (node instanceof List<?> list) {
                if (!list.isEmpty() && list.get(0) instanceof Map) {
                    return (List<Map<String, Object>>) list;
                }
            } else if (node instanceof Map<?, ?> map) {
                for (Object value : map.values()) {
                    if (value instanceof Map || value instanceof List) {
                        queue.add(value);
                    }
                }
            }
        }
        return List.of();
    }
}
