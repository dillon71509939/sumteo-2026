package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.constant.LlmUseCase;
import kr.ac.kopo.sumteo.domain.LlmExecution;
import kr.ac.kopo.sumteo.dto.admin.LlmStatResponseDto;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LlmExecutionRepository extends JpaRepository<LlmExecution, Long> {

    /** LLM 기록 목록. failedOnly = true 면 검사에 떨어졌거나 대체를 적용한 것만 */
    @Query("""
            SELECT x
            FROM LlmExecution x
            WHERE (:useCase IS NULL OR x.useCase = :useCase)
              AND (:failedOnly = FALSE OR x.fallbackApplied = TRUE OR x.factCheck = FALSE OR x.formatCheck = FALSE)
            ORDER BY x.llmExecutionId DESC
            """)
    List<LlmExecution> findAllLlmExecution(@Param("useCase") LlmUseCase useCase, @Param("failedOnly") boolean failedOnly, Pageable pageable);

    /** 쓰임새(①②③)별 호출 수 · 대체 적용 수 · 사실 검사 탈락 수 · 평균 응답 시간 */
    @Query("""
            SELECT new kr.ac.kopo.sumteo.dto.admin.LlmStatResponseDto(
                       x.useCase,
                       COUNT(x),
                       SUM(CASE WHEN x.fallbackApplied = TRUE THEN 1L ELSE 0L END),
                       SUM(CASE WHEN x.factCheck = FALSE THEN 1L ELSE 0L END),
                       AVG(x.latencyMs))
            FROM LlmExecution x
            GROUP BY x.useCase
            """)
    List<LlmStatResponseDto> findStatByUseCase();
}
