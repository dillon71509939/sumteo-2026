package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.constant.DeliveryStatus;
import kr.ac.kopo.sumteo.constant.RecipientType;
import kr.ac.kopo.sumteo.dto.notification.SendNotificationRequestDto;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.service.GuidanceFlowService;
import kr.ac.kopo.sumteo.service.NotificationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@Tag(name = "발송 (Notification)", description = "부모님 문자 · 보호자 알림 발송과 재시도 — API 명세서 34~36")
@RestController
@RequiredArgsConstructor
@RequestMapping("/notifications")
public class NotificationController {

    private final GuidanceFlowService guidanceFlowService;
    private final NotificationService notificationService;

    @Operation(summary = "안내 다시 보내기 (ADMIN)", description = "안내 1건을 다시 처리합니다(추천 → 문장 → 발송). 이미 보낸 수신자는 건너뜁니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { caseId, created } — created 는 새로 만든 발송 건수"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_GUIDANCE_CASE")
    })
    @PostMapping("/send")
    public ResponseEntity<?> send(@Valid @RequestBody SendNotificationRequestDto request) {
        return ResponseUtil.SUCCESS(guidanceFlowService.resend(request.caseId()));
    }

    @Operation(summary = "발송 재시도 (ADMIN)", description = "실패(FAILED)한 발송만. 처음 1번 + 재시도 3번 = 최대 4번")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { notificationId, attemptNo, status, errorCode }"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_NOTIFICATION"),
            @ApiResponse(responseCode = "409", description = "NOT_RETRYABLE · RETRY_LIMIT_REACHED")
    })
    @PostMapping("/{notificationId}/retry")
    public ResponseEntity<?> retry(@PathVariable Long notificationId) {
        return ResponseUtil.SUCCESS(guidanceFlowService.retry(notificationId));
    }

    @Operation(summary = "발송 결과·시도 이력", description = "caseId · status · recipientType(ELDER/GUARDIAN) · date(2026-12-08) 로 거릅니다. 보호자는 내 부모님 것만 (최근 200건)")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: [ { notificationId, recipientType, channelCode, statusCode, messageSnapshot, attempts: [ … ] } ]")})
    @GetMapping
    public ResponseEntity<?> findAllNotification(@AuthenticationPrincipal JwtPrincipal loginUser,
                                                 @RequestParam(required = false) Long caseId,
                                                 @RequestParam(required = false) DeliveryStatus status,
                                                 @RequestParam(required = false) RecipientType recipientType,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseUtil.SUCCESS(notificationService.findAllNotification(loginUser, caseId, status, recipientType, date));
    }
}
