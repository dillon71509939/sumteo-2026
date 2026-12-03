package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kr.ac.kopo.sumteo.dto.message.ComposeMessageRequestDto;
import kr.ac.kopo.sumteo.service.MessageService;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "안내문 (Message)", description = "안내문 생성·사실 확인 (LLM③) — API 명세서 33")
@RestController
@RequiredArgsConstructor
@RequestMapping("/messages")
public class MessageController {

    private final MessageService messageService;

    @Operation(summary = "안내문 미리보기 (ADMIN)", description = "보내지 않고 문장만 만듭니다. origin: RULE(기본 문장) · LLM")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "data: { text, origin, llmExecutionId, selectedCount }"),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND_GUIDANCE_CASE")
    })
    @PostMapping("/compose")
    public ResponseEntity<?> compose(@Valid @RequestBody ComposeMessageRequestDto request) {
        return ResponseUtil.SUCCESS(messageService.preview(request));
    }
}
