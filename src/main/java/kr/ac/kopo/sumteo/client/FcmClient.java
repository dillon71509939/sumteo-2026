package kr.ac.kopo.sumteo.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

/**
 * 앱 알림(PUSH) — FCM HTTP v1 (API 명세서 38번).
 * 순서: 서비스 계정 파일의 비밀키로 서명한 글 → 구글에서 접근 토큰 받기 → 그 토큰으로 메시지 보내기.
 * 서비스 계정 파일 경로(sumteo.sender.fcm-service-account-file)가 비어 있으면 꺼진 상태다.
 * ※ 보호자 앱이 아직 웹앱이라 실제 기기 토큰으로는 확인하지 못했다.
 */
@Component
@RequiredArgsConstructor
public class FcmClient {

    private final ObjectMapper objectMapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Value("${sumteo.sender.fcm-service-account-file}")
    private String serviceAccountFile;

    private String projectId, clientEmail;
    private PrivateKey privateKey;
    private String cachedToken;
    private long cachedTokenExpiresAt;   // 초

    public boolean enabled() {
        return serviceAccountFile != null && !serviceAccountFile.isBlank();
    }

    public MessageSender.Outcome send(String deviceToken, String title, String text) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("message",
                Map.of("token", deviceToken, "notification", Map.of("title", title, "body", text))));
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://fcm.googleapis.com/v1/projects/" + projectId() + "/messages:send"))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + accessToken())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException e) {
            return MessageSender.Outcome.unknown("FCM_TIMEOUT");   // 요청은 나갔는데 응답을 모름 → UNKNOWN (규칙 2)
        }
        if (response.statusCode() / 100 == 2) {
            return MessageSender.Outcome.sent(objectMapper.readTree(response.body()).path("name").asText());
        }
        if (response.statusCode() == 404 || response.statusCode() == 400) {
            return MessageSender.Outcome.failed("FCM_INVALID_TOKEN");
        }
        return MessageSender.Outcome.failed("FCM_HTTP_" + response.statusCode());
    }

    private String projectId() throws Exception {
        loadServiceAccount();
        return projectId;
    }

    /** 서비스 계정 파일을 처음 쓸 때 한 번 읽는다 */
    private synchronized void loadServiceAccount() throws Exception {
        if (privateKey != null) {
            return;
        }
        JsonNode account = objectMapper.readTree(Files.readString(Path.of(serviceAccountFile)));
        projectId = account.path("project_id").asText();
        clientEmail = account.path("client_email").asText();
        String pem = account.path("private_key").asText().replaceAll("-----\\w+ PRIVATE KEY-----", "").replaceAll("\\s", "");
        privateKey = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
    }

    /** 구글 접근 토큰. 1시간짜리라 받아 둔 것을 만료 1분 전까지 다시 쓴다 */
    private synchronized String accessToken() throws Exception {
        loadServiceAccount();
        long now = System.currentTimeMillis() / 1000;
        if (cachedToken != null && now < cachedTokenExpiresAt - 60) {
            return cachedToken;
        }
        String header = base64Url("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String claims = base64Url(objectMapper.writeValueAsBytes(Map.of(
                "iss", clientEmail,
                "scope", "https://www.googleapis.com/auth/firebase.messaging",
                "aud", "https://oauth2.googleapis.com/token",
                "iat", now, "exp", now + 3600)));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(privateKey);
        signature.update((header + "." + claims).getBytes(StandardCharsets.UTF_8));
        String assertion = header + "." + claims + "." + base64Url(signature.sign());
        String form = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", StandardCharsets.UTF_8) + "&assertion=" + assertion;
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create("https://oauth2.googleapis.com/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
        JsonNode json = objectMapper.readTree(response.body());
        cachedToken = json.path("access_token").asText();
        cachedTokenExpiresAt = now + json.path("expires_in").asLong(3600);
        return cachedToken;
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
