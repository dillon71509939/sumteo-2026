package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import kr.ac.kopo.sumteo.service.AdminService;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "상태 (Health)", description = "서버가 켜져 있는지, 어떤 모드인지")
@RestController
@RequiredArgsConstructor
public class HealthController {

    private final AdminService adminService;

    @Operation(summary = "서버 상태", description = "시연 모드 여부 · LLM · 공공 API 가 켜져 있는지. **인증 불필요**")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: { ok, demo, llm, publicData, time, escalateMinutes }")})
    @SecurityRequirements
    @GetMapping("/health")
    public ResponseEntity<?> health() {
        return ResponseUtil.SUCCESS(adminService.findHealth());
    }
}
