package kr.ac.kopo.sumteo.repository;

import java.util.List;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import kr.ac.kopo.sumteo.domain.RecommendationRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RecommendationRunRepository extends JpaRepository<RecommendationRun, Long> {

    /** 안내 1건의 가장 최근 추천 (격상·현재 위치 재조회로 여러 번 돌았을 수 있다) */
    Optional<RecommendationRun> findFirstByCaseIdOrderByRunIdDesc(Long caseId);

    // ── 계정 삭제 (AdminService.deleteUser) ──
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM RecommendationRun r WHERE r.elderId IN :elderIds")
    int deleteByElderIds(@Param("elderIds") List<Long> elderIds);
}
