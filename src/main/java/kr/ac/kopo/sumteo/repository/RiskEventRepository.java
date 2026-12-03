package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.constant.RiskStatus;
import kr.ac.kopo.sumteo.constant.RiskType;
import kr.ac.kopo.sumteo.domain.RiskEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RiskEventRepository extends JpaRepository<RiskEvent, Long> {

    /** 그 지역·그 종류로 지금 발효 중인 특보 (F5 판정의 기준) */
    Optional<RiskEvent> findFirstByRegion_RegionIdAndRiskTypeAndStatusOrderByRiskEventIdDesc(Long regionId, RiskType riskType, RiskStatus status);

    /** 같은 날 같은 지역·종류로 이미 만든 특보 수 (event_key 가 같거나 "#2" 처럼 번호가 붙은 것) */
    long countByEventKeyOrEventKeyStartingWith(String eventKey, String eventKeyPrefix);

    /** 특보 목록. status 가 null 이면 해제된 것까지 전부 */
    @Query("""
            SELECT ev
            FROM RiskEvent ev
            JOIN FETCH ev.region
            WHERE (:status IS NULL OR ev.status = :status)
            ORDER BY ev.riskEventId DESC
            """)
    List<RiskEvent> findAllRiskEvent(@Param("status") RiskStatus status, Pageable pageable);

    long countByStatus(RiskStatus status);
}
