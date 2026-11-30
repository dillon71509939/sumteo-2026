package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.domain.ElderProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ElderProfileRepository extends JpaRepository<ElderProfile, Long> {

    List<ElderProfile> findByPhone(String phone);

    /**
     * F6 안내 대상: 특보 지역에 등록되고 문자에 동의한 부모님.
     * 시 단위 특보(인천광역시)면 하위 군·구를 포함한다. 단 특보구역 코드가 따로 있는 군(강화·옹진)은
     * 그 군 이름으로 특보가 따로 오므로 포함하지 않는다.
     */
    @Query("""
            SELECT e
            FROM ElderProfile e
            JOIN e.region r
            WHERE e.consentSms = TRUE
              AND (r.regionId = :regionId
                   OR (r.parent.regionId = :regionId AND r.kmaAreaCode IS NULL))
            ORDER BY e.elderId
            """)
    List<ElderProfile> findGuidanceTargets(@Param("regionId") Long regionId);
}
