package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.domain.CandidateEvaluation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CandidateEvaluationRepository extends JpaRepository<CandidateEvaluation, Long> {

    /** 추천 1회의 후보 전부. 화면에 쉼터 이름·주소가 같이 나가므로 쉼터를 한 번에 읽어 온다 */
    @Query("""
            SELECT ce
            FROM CandidateEvaluation ce
            JOIN FETCH ce.shelter
            WHERE ce.runId = :runId
            ORDER BY ce.distanceM
            """)
    List<CandidateEvaluation> findAllByRunId(@Param("runId") Long runId);
}
