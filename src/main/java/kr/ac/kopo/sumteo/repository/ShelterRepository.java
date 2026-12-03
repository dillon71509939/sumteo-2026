package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.constant.EligibilityCode;
import kr.ac.kopo.sumteo.constant.HoursStatus;
import kr.ac.kopo.sumteo.constant.ShelterType;
import kr.ac.kopo.sumteo.domain.Shelter;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ShelterRepository extends JpaRepository<Shelter, Long> {

    /** F7 추천 후보: 그 종류(무더위/한파)의 활성 쉼터 */
    List<Shelter> findByActiveTrueAndShelterType(ShelterType shelterType);

    /** 같은 원천의 같은 시설번호로 이미 올린 쉼터 (있으면 새로 만들지 않고 고친다) */
    @Query("""
            SELECT s
            FROM Shelter s
            JOIN s.currentSourceRecord r
            WHERE r.sourceName = :sourceName
              AND r.datasetCode = :datasetCode
              AND r.sourceKey = :sourceKey
            """)
    List<Shelter> findBySource(@Param("sourceName") String sourceName, @Param("datasetCode") String datasetCode,
                               @Param("sourceKey") String sourceKey);

    /** 쉼터 목록 검색. 조건이 null 이면 그 조건은 무시한다 */
    @Query("""
            SELECT s
            FROM Shelter s
            JOIN FETCH s.region
            WHERE (:regionId IS NULL OR s.region.regionId = :regionId)
              AND (:shelterType IS NULL OR s.shelterType = :shelterType)
              AND (:keyword IS NULL OR s.shelterName LIKE CONCAT('%', :keyword, '%') OR s.address LIKE CONCAT('%', :keyword, '%'))
            ORDER BY s.shelterId DESC
            """)
    List<Shelter> findAllShelter(@Param("regionId") Long regionId, @Param("shelterType") ShelterType shelterType,
                                 @Param("keyword") String keyword, Pageable pageable);

    // ── 관리자 지표 ──
    long countByActiveTrue();

    long countByActiveTrueAndShelterType(ShelterType shelterType);

    long countByActiveTrueAndEligibilityCode(EligibilityCode eligibilityCode);

    long countByActiveTrueAndHoursStatusNot(HoursStatus hoursStatus);
}
