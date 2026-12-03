package kr.ac.kopo.sumteo.dto.admin;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.LlmExecution;
import kr.ac.kopo.sumteo.util.ParseUtil;
import lombok.Getter;

import java.time.LocalDateTime;

/** LLM 기록 한 줄. inputPreview·outputPreview = 앞 300글자 */
@Getter
public class FindAllLlmExecutionResponseDto {
    private final Long llmExecutionId;
    private final LlmUseCase useCase;
    private final String modelName;
    private final String promptVersion;
    private final Boolean formatCheck;
    private final Boolean factCheck;
    private final LlmFailReason failReason;
    private final Boolean fallbackApplied;
    private final Integer latencyMs;
    private final LocalDateTime executedAt;
    private final Long sourceRecordId;
    private final Long caseId;
    private final Long runId;
    private final Long reviewedBy;
    private final String reviewer;
    private final String inputPreview;
    private final String outputPreview;

    public FindAllLlmExecutionResponseDto(LlmExecution execution, String reviewer) {
        this.llmExecutionId = execution.getLlmExecutionId();
        this.useCase = execution.getUseCase();
        this.modelName = execution.getModelName();
        this.promptVersion = execution.getPromptVersion();
        this.formatCheck = execution.getFormatCheck();
        this.factCheck = execution.getFactCheck();
        this.failReason = execution.getFailReason();
        this.fallbackApplied = execution.getFallbackApplied();
        this.latencyMs = execution.getLatencyMs();
        this.executedAt = execution.getExecutedAt();
        this.sourceRecordId = execution.getSourceRecordId();
        this.caseId = execution.getCaseId();
        this.runId = execution.getRunId();
        this.reviewedBy = execution.getReviewedBy();
        this.reviewer = reviewer;
        this.inputPreview = ParseUtil.cut(execution.getInputMasked(), 300);
        this.outputPreview = ParseUtil.cut(execution.getRawOutput(), 300);
    }
}
