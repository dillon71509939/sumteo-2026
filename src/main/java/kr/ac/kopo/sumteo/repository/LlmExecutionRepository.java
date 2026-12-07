package kr.ac.kopo.sumteo.repository;

import org.springframework.data.jpa.repository.Modifying;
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

    /** 그 쓰임새의 호출 중 결과를 쓰지 못한 것 (LLM② 가 읽지 못한 문장을 다시 묻지 않으려고 본다) */
    List<LlmExecution> findByUseCaseAndFallbackAppliedTrue(LlmUseCase useCase);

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

    // ── 계정 삭제 (AdminService.deleteUser) ──
    /** 그 부모님들의 안내 · 추천에 딸린 LLM 기록(안내문)을 지운다 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            DELETE FROM LlmExecution x
            WHERE x.caseId IN (SELECT c.caseId FROM GuidanceCase c WHERE c.elder.elderId IN :elderIds)
               OR x.runId IN (SELECT r.runId FROM RecommendationRun r WHERE r.elderId IN :elderIds)
            """)
    int deleteByElderIds(@Param("elderIds") List<Long> elderIds);
}
