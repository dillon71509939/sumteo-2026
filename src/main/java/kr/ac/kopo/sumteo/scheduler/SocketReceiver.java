package kr.ac.kopo.sumteo.scheduler;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import kr.ac.kopo.sumteo.constant.ResponseStatus;
import kr.ac.kopo.sumteo.constant.ShelterType;
import kr.ac.kopo.sumteo.dto.ResponseDto;
import kr.ac.kopo.sumteo.dto.source.ImportSourceResponseDto;
import kr.ac.kopo.sumteo.service.SourceImportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * F1 의 세 번째 입구: 소켓. (파일 = API 20번, HTTP = 공공 API, 소켓 = 여기)
 * 다른 서버가 TCP 로 접속해 CSV 글자를 보내면 받아서 SourceImportService 로 넘긴다. 처리 방식은 파일 올리기와 완전히 같다.
 * 웹 요청(8080)과 따로, 서버가 켜질 때 별도 스레드 하나가 이 포트에서 접속을 기다린다.
 *
 * 주고받는 형식 (UTF-8, 줄 단위)
 *   보내는 쪽 →  #source=PROF_SERVER dataset=W11 type=HEAT     (선택. 없으면 SOCKET / SOCKET / HEAT)
 *                시설명,위도,경도,...                           (CSV 첫 줄 = 열 이름)
 *                남동구청,37.44,126.73,...
 *                #END                                          (또는 보내기를 끝내고 연결을 닫음)
 *   ← 받는 쪽    {"status":"SUCCESS","code":200,"data":{"total":..,"ok":..,"review":..,"rejected":..}}
 *
 * sumteo.ingest.socket-port 가 0 이면 켜지 않는다. 상대 서버의 실제 형식이 정해지면 이 클래스의 읽는 부분만 맞추면 된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SocketReceiver {

    private final SourceImportService sourceImportService;
    private final ObjectMapper objectMapper;

    @Value("${sumteo.ingest.socket-port}")
    private int port;

    /** 서버가 켜질 때 한 번: 접속을 기다리는 스레드를 띄운다 */
    @PostConstruct
    void start() {
        if (port <= 0) {
            return;
        }
        Thread thread = new Thread(this::acceptLoop, "sumteo-socket");
        thread.setDaemon(true);   // 서버가 꺼지면 같이 끝난다
        thread.start();
        log.info("[소켓] 수신 대기: 포트 {}", port);
    }

    private void acceptLoop() {
        try (ServerSocket server = new ServerSocket(port)) {
            while (true) {
                Socket client = server.accept();   // 접속을 기다린다
                try (client) {
                    handle(client);                // 한 번에 한 접속씩 (데이터 수신은 드물게 일어난다)
                } catch (Exception e) {
                    log.warn("[소켓] 처리 실패: {}", e.toString());
                }
            }
        } catch (IOException e) {
            log.warn("[소켓] 포트 {} 를 열 수 없습니다: {}", port, e.getMessage());
        }
    }

    private void handle(Socket client) throws IOException {
        client.setSoTimeout(30_000);
        BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
        Writer out = new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8);

        String source = "SOCKET", dataset = "SOCKET", type = "HEAT";
        StringBuilder csv = new StringBuilder();
        String line;
        while ((line = in.readLine()) != null) {
            if (line.strip().equals("#END")) {
                break;
            }
            if (line.startsWith("#")) {            // 머리줄: #source=.. dataset=.. type=..
                for (String part : line.substring(1).trim().split("\\s+")) {
                    String[] keyValue = part.split("=", 2);
                    if (keyValue.length != 2) {
                        continue;
                    }
                    switch (keyValue[0]) {
                        case "source" -> source = keyValue[1];
                        case "dataset" -> dataset = keyValue[1];
                        case "type" -> type = keyValue[1].toUpperCase();
                        default -> { }
                    }
                }
                continue;
            }
            csv.append(line).append('\n');
        }

        ResponseDto<?> reply;
        try {
            ImportSourceResponseDto summary = sourceImportService.importCsv(source, dataset, ShelterType.valueOf(type), csv.toString());
            reply = new ResponseDto<>(ResponseStatus.SUCCESS, 200, summary);
            log.info("[소켓] {} → {}줄 (정상 {} · 확인필요 {} · 격리 {})",
                    client.getRemoteSocketAddress(), summary.total(), summary.ok(), summary.review(), summary.rejected());
        } catch (RuntimeException e) {             // type 이 HEAT·COLD 가 아님, CSV 줄이 모자람 등
            reply = new ResponseDto<>(ResponseStatus.ERROR, 400, e.getMessage());
        }
        out.write(objectMapper.writeValueAsString(reply) + "\n");
        out.flush();
    }
}
