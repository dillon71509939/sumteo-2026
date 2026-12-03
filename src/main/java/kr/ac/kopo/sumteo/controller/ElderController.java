package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.dto.elder.CreateElderRequestDto;
import kr.ac.kopo.sumteo.dto.elder.UpdateElderConsentRequestDto;
import kr.ac.kopo.sumteo.dto.elder.UpdateElderRequestDto;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.service.ElderService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "부모님 (Elder)", description = "부모님 등록 · 조회 · 수정 · 문자 동의 — API 명세서 7~10")
@RestController
@RequiredArgsConstructor
@RequestMapping("/elders")
public class ElderController {

    private final ElderService elderService;

    @Operation(summary = "부모님 등록", description = "등록한 보호자는 바로 활성 연결이 됩니다. regionId 는 인천의 군·구.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { elderId, careLinkId }"),
            @ApiResponse(responseCode = "400", description = "INVALID_REQUEST · INVALID_REGION · INVALID_COORDINATE")
    })
    @PostMapping
    public ResponseEntity<?> addElder(@AuthenticationPrincipal JwtPrincipal loginUser,
                                      @Valid @RequestBody CreateElderRequestDto request) {
        return ResponseUtil.SUCCESS(elderService.save(loginUser.getUserId(), request));
    }

    @Operation(summary = "부모님 상세", description = "등록 정보 + 연결된 보호자 수 + 최근 안내 5건. 연결된 보호자와 관리자만.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: 부모님 상세"),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN_ACCESS (연결되지 않은 부모님)"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_ELDER")
    })
    @GetMapping("/{elderId}")
    public ResponseEntity<?> findOne(@AuthenticationPrincipal JwtPrincipal loginUser, @PathVariable Long elderId) {
        return ResponseUtil.SUCCESS(elderService.findOne(loginUser, elderId));
    }

    @Operation(summary = "부모님 정보 수정", description = "사시는 지역이 바뀌면 진행 중이던 안내는 종료됩니다(REGION_CHANGED).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { elderId, regionChanged }"),
            @ApiResponse(responseCode = "400", description = "INVALID_REQUEST · INVALID_REGION · INVALID_COORDINATE"),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN_ACCESS"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_ELDER")
    })
    @PutMapping("/{elderId}")
    public ResponseEntity<?> updateElder(@AuthenticationPrincipal JwtPrincipal loginUser, @PathVariable Long elderId,
                                         @Valid @RequestBody UpdateElderRequestDto request) {
        return ResponseUtil.SUCCESS(elderService.updateElder(loginUser, elderId, request));
    }

    @Operation(summary = "문자 수신 동의 등록·철회", description = "철회하면 진행 중이던 안내는 종료됩니다(CONSENT_REVOKED).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { elderId, consentSms }"),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN_ACCESS"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_ELDER")
    })
    @PutMapping("/{elderId}/consent")
    public ResponseEntity<?> updateConsent(@AuthenticationPrincipal JwtPrincipal loginUser, @PathVariable Long elderId,
                                           @Valid @RequestBody UpdateElderConsentRequestDto request) {
        return ResponseUtil.SUCCESS(elderService.updateConsent(loginUser, elderId, request));
    }
}
