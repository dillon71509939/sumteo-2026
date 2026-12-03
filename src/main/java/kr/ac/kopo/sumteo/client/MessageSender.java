package kr.ac.kopo.sumteo.client;

import kr.ac.kopo.sumteo.constant.AttemptStatus;
import kr.ac.kopo.sumteo.constant.ChannelCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 실제로 내보내는 곳 (F10, API 명세서 38·39번). 채널 = notification_delivery.channel_code.
 *   MOCK  : 보내지 않고 서버 콘솔(Run 창)에 문장을 찍은 뒤 성공 처리 (시연)
 *   SMS   : 실 문자 공급자는 미정 → sms-mode=mock 이면 콘솔에 찍고 성공 처리 (기획안 F10 "문자는 모의 발송")
 *   PUSH  : FCM (FcmClient)
 *   EMAIL : SMTP 로 메일 한 통 (시험용 채널 — 규칙 11)
 * 결과는 SENT · FAILED · UNKNOWN 중 하나 (규칙 2). 요청은 나갔는데 응답을 못 받은 경우만 UNKNOWN 이다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MessageSender {

    /** 한 번 보내 본 결과 */
    public record Outcome(AttemptStatus status, String providerMessageId, String errorCode) {
        public static Outcome sent(String providerMessageId) {
            return new Outcome(AttemptStatus.SENT, providerMessageId, null);
        }

        public static Outcome failed(String errorCode) {
            return new Outcome(AttemptStatus.FAILED, null, errorCode);
        }

        public static Outcome unknown(String errorCode) {
            return new Outcome(AttemptStatus.UNKNOWN, null, errorCode);
        }
    }

    private final FcmClient fcmClient;

    @Value("${sumteo.sender.sms-mode}")
    private String smsMode;
    @Value("${sumteo.sender.smtp.host}")
    private String smtpHost;
    @Value("${sumteo.sender.smtp.port}")
    private int smtpPort;
    @Value("${sumteo.sender.smtp.user}")
    private String smtpUser;
    @Value("${sumteo.sender.smtp.password}")
    private String smtpPassword;
    @Value("${sumteo.sender.smtp.from}")
    private String smtpFrom;

    /** @param address SMS=전화번호, PUSH=기기 토큰, EMAIL=메일 주소, MOCK=표시용 글자 */
    public Outcome send(ChannelCode channel, String address, String title, String text) {
        try {
            return switch (channel) {
                case MOCK -> {
                    log.info("[MOCK 발송] {} → {}\n{}", title, address, text);
                    yield Outcome.sent("mock-" + System.currentTimeMillis());
                }
                case SMS -> {
                    if ("mock".equalsIgnoreCase(smsMode)) {
                        log.info("[SMS 모의] → {}\n{}", address, text);
                        yield Outcome.sent("sms-mock-" + System.currentTimeMillis());
                    }
                    yield Outcome.failed("SMS_PROVIDER_NOT_CONFIGURED");
                }
                case PUSH -> {
                    if (!fcmClient.enabled()) {
                        yield Outcome.failed("FCM_NOT_CONFIGURED");
                    }
                    if (address == null || address.isBlank()) {
                        yield Outcome.failed("NO_PUSH_TOKEN");
                    }
                    yield fcmClient.send(address, title, text);
                }
                case EMAIL -> {
                    if (smtpHost == null || smtpHost.isBlank()) {
                        yield Outcome.failed("SMTP_NOT_CONFIGURED");
                    }
                    yield sendMail(address, title, text);
                }
            };
        } catch (Exception e) {
            log.warn("[발송 예외] channel={}, {}", channel, e.toString());
            return Outcome.failed("EXCEPTION:" + e.getClass().getSimpleName());
        }
    }

    // ---------- EMAIL: SMTP 대화를 직접 한다 (SMTPS 465, AUTH LOGIN). 서버가 한 줄 답하면 다음 줄을 보낸다 ----------
    private Outcome sendMail(String to, String subject, String body) {
        String from = smtpFrom == null || smtpFrom.isBlank() ? smtpUser : smtpFrom;
        try (SSLSocket socket = (SSLSocket) SSLSocketFactory.getDefault().createSocket(smtpHost, smtpPort)) {
            socket.setSoTimeout(15000);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            Writer out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
            expect(in, "220");
            command(out, in, "EHLO sumteo", "250");
            command(out, in, "AUTH LOGIN", "334");
            command(out, in, base64(smtpUser), "334");
            command(out, in, base64(smtpPassword), "235");
            command(out, in, "MAIL FROM:<" + from + ">", "250");
            command(out, in, "RCPT TO:<" + to + ">", "250");
            command(out, in, "DATA", "354");
            String message = "From: " + from + "\r\nTo: " + to + "\r\nSubject: =?UTF-8?B?" + base64(subject) + "?=\r\n"
                    + "MIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n"
                    + body.replace("\n.", "\n..") + "\r\n.";
            String reply = command(out, in, message, "250");
            command(out, in, "QUIT", "221");
            return Outcome.sent("smtp:" + reply.replaceAll("\\s+", " ").trim());
        } catch (IOException e) {
            return Outcome.failed("SMTP_IO");
        }
    }

    private static String command(Writer out, BufferedReader in, String line, String expectedCode) throws IOException {
        out.write(line + "\r\n");
        out.flush();
        return expect(in, expectedCode);
    }

    /** 서버 답의 마지막 줄이 기대한 코드로 시작하는지 확인한다 ("250-..." 처럼 - 가 붙은 줄은 이어지는 줄) */
    private static String expect(BufferedReader in, String expectedCode) throws IOException {
        String line, last;
        do {
            line = in.readLine();
            if (line == null) {
                throw new IOException("SMTP 연결 종료");
            }
            last = line;
        } while (line.length() >= 4 && line.charAt(3) == '-');
        if (!last.startsWith(expectedCode)) {
            throw new IOException("SMTP 응답 " + last);
        }
        return last;
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
