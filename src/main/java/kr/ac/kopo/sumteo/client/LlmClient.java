package kr.ac.kopo.sumteo.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import kr.ac.kopo.sumteo.constant.LlmFailReason;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * LLM 호출 창구. OpenAI 호환 /chat/completions 형식 (OpenAI·Ollama 등 같은 형식이면 base-url 만 바꿔 쓴다).
 * 설정(sumteo.llm.base-url)이 비어 있으면 꺼진 상태 → 부르는 쪽(LlmService)이 템플릿·미상으로 대체한다.
 * 여기서는 "보내고 받기"만 한다. 받은 답이 쓸 만한지 검사하는 것은 LlmService 의 일이다.
 */
@Component
@RequiredArgsConstructor
public class LlmClient {

    /** 호출 결과. ok=false 면 failReason 에 이유가 들어 있다 */
    public record Result(boolean ok, String text, LlmFailReason failReason, int latencyMs, String model) {
    }

    private final ObjectMapper objectMapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Value("${sumteo.llm.base-url}")
    private String baseUrl;
    @Value("${sumteo.llm.api-key}")
    private String apiKey;
    @Value("${sumteo.llm.model}")
    private String model;
    @Value("${sumteo.llm.timeout-sec}")
    private int timeoutSec;

    public boolean enabled() {
        return baseUrl != null && !baseUrl.isBlank();
    }

    public String model() {
        return model;
    }

    /** system(역할·규칙) + user(자료) 를 한 번 보내고 답 글자를 받는다. 자동 재시도는 하지 않는다 (규칙 11) */
    public Result complete(String system, String user) {
        if (!enabled()) {
            return new Result(false, null, LlmFailReason.LIMIT_REACHED, 0, model);
        }
        long startedAt = System.currentTimeMillis();
        try {
            String body = objectMapper.writeValueAsString(Map.of(
                    "model", model,
                    "temperature", 0,
                    "messages", List.of(
                            Map.of("role", "system", "content", system),
                            Map.of("role", "user", "content", user))));
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl.replaceAll("/$", "") + "/chat/completions"))
                    .timeout(Duration.ofSeconds(timeoutSec))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            if (apiKey != null && !apiKey.isBlank()) {
                request.header("Authorization", "Bearer " + apiKey);
            }
            HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            int latency = (int) (System.currentTimeMillis() - startedAt);
            if (response.statusCode() == 429) {   // LLM 쪽 사용량 초과. 부르는 쪽이 이걸 보고 더 부르지 않는다
                return new Result(false, response.body(), LlmFailReason.LIMIT_REACHED, latency, model);
            }
            if (response.statusCode() / 100 != 2) {
                return new Result(false, response.body(), LlmFailReason.PARSE_ERROR, latency, model);
            }
            JsonNode content = objectMapper.readTree(response.body()).path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || content.isNull()) {
                return new Result(false, response.body(), LlmFailReason.PARSE_ERROR, latency, model);
            }
            return new Result(true, content.asText(), null, latency, model);
        } catch (HttpTimeoutException e) {
            return new Result(false, null, LlmFailReason.TIMEOUT, (int) (System.currentTimeMillis() - startedAt), model);
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return new Result(false, e.toString(), LlmFailReason.PARSE_ERROR, (int) (System.currentTimeMillis() - startedAt), model);
        }
    }

    /** 모델이 ```json ... ``` 로 감싸서 주는 경우 껍데기를 벗긴다 */
    public static String stripFence(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim();
        if (t.startsWith("```")) {
            t = t.substring(t.indexOf('\n') + 1);
            int end = t.lastIndexOf("```");
            if (end >= 0) {
                t = t.substring(0, end);
            }
        }
        return t.trim();
    }
}
