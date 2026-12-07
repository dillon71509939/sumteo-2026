package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import kr.ac.kopo.sumteo.constant.LlmUseCase;
import kr.ac.kopo.sumteo.constant.Role;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.dto.admin.UpdateUserProfileRequestDto;
import kr.ac.kopo.sumteo.dto.admin.ReviewLlmExecutionRequestDto;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.service.AdminService;
import kr.ac.kopo.sumteo.service.CareLinkService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "관리자 (Admin)", description = "요약 지표 · LLM 기록 검토 · 연결 승인 (ADMIN) — API 명세서 44~47 + 사용자 목록 · 수정 · 삭제(제출 뒤 추가)")
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin")
public class AdminController {

    private final AdminService adminService;
    private final CareLinkService careLinkService;

    @Operation(summary = "사용자 목록", description = "관리자가 아이디·이름·전화번호와 역할로 검색합니다. 전화번호는 가운데를 가려서 돌려줍니다. 페이지는 0부터 시작하며 20명씩 표시합니다.")
    @GetMapping("/users")
    public ResponseEntity<?> findUsers(@RequestParam(defaultValue = "") String q,
                                       @RequestParam(required = false) Role role,
                                       @RequestParam(defaultValue = "0") int page) {
        return ResponseUtil.SUCCESS(adminService.findUsers(q, role, page));
    }

    @Operation(summary = "사용자 상세 및 부모님 연결 조회")
    @GetMapping("/users/{userId}")
    public ResponseEntity<?> findUserDetail(@PathVariable Long userId, @AuthenticationPrincipal JwtPrincipal loginUser) {
        return ResponseUtil.SUCCESS(adminService.findUserDetail(userId, loginUser.getUserId()));
    }

    @Operation(summary = "사용자 이름·전화번호 수정")
    @PutMapping("/users/{userId}/profile")
    public ResponseEntity<?> updateUserProfile(@PathVariable Long userId,
                                               @Valid @RequestBody UpdateUserProfileRequestDto request) {
        return ResponseUtil.SUCCESS(adminService.updateUserProfile(userId, request));
    }

    @Operation(summary = "계정 삭제", description = "보호자 계정을 지웁니다(되돌릴 수 없음). 이 보호자만 모시던 부모님과 그 안내 · 발송 기록도 함께 지우고, 다른 보호자가 있는 부모님은 남깁니다. 관리자 계정 · 내 계정은 409")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { userId, deletedElders, keptElders }"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_USER"),
            @ApiResponse(responseCode = "409", description = "CANNOT_DELETE_USER")
    })
    @DeleteMapping("/users/{userId}")
    public ResponseEntity<?> deleteUser(@PathVariable Long userId, @AuthenticationPrincipal JwtPrincipal loginUser) {
        return ResponseUtil.SUCCESS(adminService.deleteUser(userId, loginUser.getUserId()));
    }

    @Operation(summary = "대시보드 (ADMIN)", description = "정상·제외 건수 · 발송 성공률 · 열람률 · 2차 알림 건수 (기획안 F13)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { sources, shelters, risk, cases, deliveries, llm, inactiveLinks, recentCases }"),
            @ApiResponse(responseCode = "403", description = "PERMISSION_DENIED")
    })
    @GetMapping("/dashboard")
    public ResponseEntity<?> findDashboard() {
        return ResponseUtil.SUCCESS(adminService.findDashboard());
    }

    @Operation(summary = "LLM 실행 기록 (ADMIN)", description = "useCase 로 거르고, failedOnly=true 면 검사에 떨어졌거나 대체를 적용한 것만 (최근 200건)")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: [ { llmExecutionId, useCase, formatCheck, factCheck, failReason, fallbackApplied, … } ]")})
    @GetMapping("/llm-executions")
    public ResponseEntity<?> findAllLlmExecution(@RequestParam(required = false) LlmUseCase useCase,
                                                 @RequestParam(defaultValue = "false") boolean failedOnly) {
        return ResponseUtil.SUCCESS(adminService.findAllLlmExecution(useCase, failedOnly));
    }

    @Operation(summary = "LLM 결과 검토 (ADMIN)", description = "누가 검토했는지 남깁니다. approve=false 면 '대체 적용'으로 표시")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { llmExecutionId, approved, reviewedBy }"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_LLM_EXECUTION")
    })
    @PutMapping("/llm-executions/{llmExecutionId}/review")
    public ResponseEntity<?> reviewLlmExecution(@AuthenticationPrincipal JwtPrincipal loginUser, @PathVariable Long llmExecutionId,
                                                @RequestBody(required = false) ReviewLlmExecutionRequestDto request) {
        return ResponseUtil.SUCCESS(adminService.reviewLlmExecution(loginUser.getUserId(), llmExecutionId, request));
    }

    @Operation(summary = "추가 보호자 연결 승인 (ADMIN)", description = "관리자 확인 대기 중인 연결을 활성으로 바꿉니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { careLinkId, status: ACTIVE }"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_CARE_LINK")
    })
    @PutMapping("/care-links/{careLinkId}/approve")
    public ResponseEntity<?> approveCareLink(@PathVariable Long careLinkId) {
        return ResponseUtil.SUCCESS(careLinkService.approveCareLink(careLinkId));
    }
}
