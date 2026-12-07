package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.constant.LocationSource;
import kr.ac.kopo.sumteo.dto.web.FindWebMapResponseDto;
import kr.ac.kopo.sumteo.dto.web.UpdateWebLocationRequestDto;
import kr.ac.kopo.sumteo.dto.web.UpdateWebLocationResponseDto;
import kr.ac.kopo.sumteo.error.exception.BaseAppException;
import kr.ac.kopo.sumteo.service.RecommendationService;
import kr.ac.kopo.sumteo.service.WalkRouteService;
import kr.ac.kopo.sumteo.service.WebGuidanceService;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Tag(name = "부모님 문자 링크 (Web)", description = "로그인 없이 주소의 토큰으로 — API 명세서 40~42")
@RestController
@RequiredArgsConstructor
@RequestMapping("/w")
@SecurityRequirements
public class WebController {

    private static final MediaType HTML = new MediaType("text", "html", StandardCharsets.UTF_8);

    private final WebGuidanceService webGuidanceService;
    private final WalkRouteService walkRouteService;
    private final RecommendationService recommendationService;

    /**
     * 이 메서드만 JSON 이 아니라 화면(HTML)을 돌려준다 — 부모님이 문자의 링크를 눌렀을 때 브라우저가 여는 주소라서.
     * 열람 시각을 기록한 뒤 화면 파일(static/w/index.html)을 그대로 내려 주고, 화면이 아래 /map 을 불러 내용을 채운다.
     */
    @Operation(summary = "안내 페이지 열람", description = "열람 시각을 기록하고 화면(HTML)을 돌려줍니다. 없는·만료된 링크는 안내 문구만.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "HTML 화면")})
    @GetMapping("/{token}")
    public ResponseEntity<String> page(@PathVariable String token) throws IOException {
        try {
            webGuidanceService.open(token);
        } catch (BaseAppException e) {
            String message = "<!doctype html><html lang=ko><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>"
                    + "<title>숨터</title><body style='font-family:sans-serif;font-size:22px;line-height:1.6;padding:24px'>"
                    + "<h1 style='font-size:28px'>숨터</h1><p>" + e.getErrorCode().getKo() + "</p><p>자녀분께 전화로 확인해 주세요.</p></body></html>";
            return ResponseEntity.ok().contentType(HTML).body(message);
        }
        String html = new ClassPathResource("static/w/index.html").getContentAsString(StandardCharsets.UTF_8);
        return ResponseEntity.ok().contentType(HTML).body(html);
    }

    @Operation(summary = "안내 내용 조회", description = "화면에 그릴 것 전부: 특보 · 문자 본문 · 추천 쉼터 · 집 위치")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { caseStatus, riskType, severityCode, shelters: [ … ], message, advice, … }"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_GUIDANCE_CASE")
    })
    @GetMapping("/{token}/map")
    public ResponseEntity<?> findMap(@PathVariable String token) {
        FindWebMapResponseDto response = webGuidanceService.findMap(token);
        // 실제 길 기준 "걸어서 몇 분". 집 위치 기준 추천이면, 서버를 다시 켠 뒤에도 등록된 집 위치로 다시 물을 수 있다
        boolean fromHome = response.getLocationSource() == LocationSource.REGISTERED;
        walkRouteService.fill(response.getShelters(), fromHome ? response.getRegisteredLat() : null, fromHome ? response.getRegisteredLng() : null);
        return ResponseUtil.SUCCESS(response);
    }

    @Operation(summary = "현재 위치로 다시 찾기", description = "지금 서 있는 곳 기준으로 쉼터를 다시 고릅니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { resultCode, shelters: [ … ] }"),
            @ApiResponse(responseCode = "400", description = "INVALID_REQUEST · INVALID_COORDINATE"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_GUIDANCE_CASE"),
            @ApiResponse(responseCode = "409", description = "GUIDANCE_CLOSED")
    })
    @PostMapping("/{token}/location")
    public ResponseEntity<?> updateLocation(@PathVariable String token, @Valid @RequestBody UpdateWebLocationRequestDto request) {
        if (request.lat() != null && request.lng() != null) {   // 추천 전에 길 시간을 미리 받아 둔다 (걸어서 20분 넘는 곳을 빼려고)
            walkRouteService.warm(request.lat(), request.lng(), recommendationService.near(request.lat(), request.lng(), null));
        }
        UpdateWebLocationResponseDto response = webGuidanceService.updateLocation(token, request);
        walkRouteService.fill(response.shelters());
        return ResponseUtil.SUCCESS(response);
    }
}
