package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.dto.carelink.CreateCareLinkRequestDto;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.service.CareLinkService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "보호자 연결 (CareLink)", description = "보호자 ↔ 부모님 연결 — API 명세서 11~13 (승인 47번은 관리자 쪽)")
@RestController
@RequiredArgsConstructor
@RequestMapping("/care-links")
public class CareLinkController {

    private final CareLinkService careLinkService;

    @Operation(summary = "내 연결 목록", description = "내가 연결된 부모님들과 가장 최근 안내 상태")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: [ { careLinkId, elderId, statusCode, displayName, … } ]")})
    @GetMapping
    public ResponseEntity<?> findAllCareLink(@AuthenticationPrincipal JwtPrincipal loginUser) {
        return ResponseUtil.SUCCESS(careLinkService.findAllCareLink(loginUser.getUserId()));
    }

    @Operation(summary = "추가 보호자 연결 요청", description = "이미 등록된 부모님을 전화번호로 찾습니다. 관리자가 승인해야 활성이 됩니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { careLinkId, status: WAITING_ADMIN }"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_ELDER (그 전화번호의 부모님이 없음)"),
            @ApiResponse(responseCode = "409", description = "ALREADY_LINKED · DUPLICATED_ELDER_PHONE")
    })
    @PostMapping
    public ResponseEntity<?> addCareLink(@AuthenticationPrincipal JwtPrincipal loginUser,
                                         @Valid @RequestBody CreateCareLinkRequestDto request) {
        return ResponseUtil.SUCCESS(careLinkService.save(loginUser.getUserId(), request));
    }

    @Operation(summary = "연결 해제", description = "본인 연결만(관리자는 모두). 그 보호자 몫의 대기 중 알림만 취소됩니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { careLinkId, status: RELEASED }"),
            @ApiResponse(responseCode = "403", description = "PERMISSION_DENIED (남의 연결)"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_CARE_LINK")
    })
    @DeleteMapping("/{careLinkId}")
    public ResponseEntity<?> deleteCareLink(@AuthenticationPrincipal JwtPrincipal loginUser, @PathVariable Long careLinkId) {
        return ResponseUtil.SUCCESS(careLinkService.releaseCareLink(loginUser, careLinkId));
    }
}
