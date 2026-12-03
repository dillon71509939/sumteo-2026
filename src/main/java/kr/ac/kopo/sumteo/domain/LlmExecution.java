package kr.ac.kopo.sumteo.domain;

import jakarta.persistence.*;
import kr.ac.kopo.sumteo.constant.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** #16 llm_execution 한 행 = LLM 호출 한 번 (성공·실패 모두 남긴다 — 규칙 11) */
@Entity
@Table(name = "llm_execution")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class LlmExecution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "llm_execution_id")
    private Long llmExecutionId;

    // 아래 네 칸은 "무엇에 대한 호출이었나"를 번호로만 기록한다 (객체로 따라갈 일이 없어 Long 으로 둔다)
    @Column(name = "source_record_id")
    private Long sourceRecordId;

    @Column(name = "case_id")
    private Long caseId;

    @Column(name = "run_id")
    private Long runId;

    @Column(name = "reviewed_by")
    private Long reviewedBy;         // 검토한 관리자의 user_id

    @Enumerated(EnumType.STRING)
    @Column(name = "use_case", nullable = false)
    private LlmUseCase useCase;

    @Column(name = "model_name", nullable = false, length = 60)
    private String modelName;

    @Column(name = "prompt_version", nullable = false, length = 20)
    private String promptVersion;

    @Column(name = "input_masked", nullable = false, columnDefinition = "TEXT")
    private String inputMasked;      // LLM 에 보낸 내용 (전화번호는 가려서)

    @Column(name = "raw_output", columnDefinition = "TEXT")
    private String rawOutput;

    @Column(name = "format_check")
    private Boolean formatCheck;     // 형식 검사 통과

    @Column(name = "fact_check")
    private Boolean factCheck;       // 사실 검사 통과 (원문·선택 쉼터와 대조)

    @Enumerated(EnumType.STRING)
    @Column(name = "fail_reason")
    private LlmFailReason failReason;

    @Column(name = "fallback_applied", nullable = false)
    private Boolean fallbackApplied; // LLM 결과 대신 템플릿·미상을 썼는가

    @Column(name = "latency_ms")
    private Integer latencyMs;

    @Column(name = "executed_at", nullable = false)
    private LocalDateTime executedAt;

    public void markFallback() {
        this.fallbackApplied = true;
    }

    /** 관리자 검토. 거부하면 "대체 적용"으로 표시한다 */
    public void review(Long reviewerId, boolean approve) {
        this.reviewedBy = reviewerId;
        if (!approve) {
            this.fallbackApplied = true;
        }
    }
}
