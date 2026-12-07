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

    /** 활성 쉼터의 번호만 (비고 다시 읽기처럼 한 곳씩 따로 처리하는 일에 쓴다) */
    @org.springframework.data.jpa.repository.Query("SELECT s.shelterId FROM Shelter s WHERE s.active = TRUE ORDER BY s.shelterId")
    List<Long> findActiveIds();

    /** 시드(database/02_seed.sql)로 넣은 시연용 샘플 쉼터 가운데 아직 쓰고 있는 것 */
    @Query("SELECT s FROM Shelter s WHERE s.active = TRUE AND s.currentSourceRecord.batchId = 'SEED'")
    List<Shelter> findActiveSamples();

    /** 공공 API · CSV 로 실제로 받은 쉼터 가운데 쓰고 있는 것의 수 */
    @Query("SELECT COUNT(s) FROM Shelter s WHERE s.active = TRUE AND s.currentSourceRecord.batchId <> 'SEED'")
    long countActiveReal();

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

    /**
     * 쉼터 목록 검색. 조건이 null 이면 그 조건은 무시한다.
     * sort: region 지역 이름순 · hours 운영시간을 아는 곳 먼저 · capacity 수용 인원 많은 순 · 그 밖(recent) 최근 등록순.
     *   고른 기준에 해당하는 CASE 만 값이 있고 나머지는 전부 NULL 이라, 실제로는 그 한 가지 + 번호 역순으로 정렬된다.
     */
    @Query("""
            SELECT s
            FROM Shelter s
            JOIN FETCH s.region rg
            WHERE (:regionId IS NULL OR rg.regionId = :regionId)
              AND (:shelterType IS NULL OR s.shelterType = :shelterType)
              AND (:keyword IS NULL OR s.shelterName LIKE CONCAT('%', :keyword, '%') OR s.address LIKE CONCAT('%', :keyword, '%'))
              AND (:closure = FALSE OR EXISTS (SELECT 1 FROM ShelterSchedule sc
                                               WHERE sc.shelter = s AND sc.current = TRUE
                                                 AND (sc.evidenceText LIKE '[비고에 휴관·미운영]%' OR sc.evidenceText LIKE '[쉬는 날 %')))
            ORDER BY
              CASE WHEN :sort = 'region' THEN rg.regionName END ASC,
              CASE WHEN :sort = 'hours' AND s.hoursStatus = kr.ac.kopo.sumteo.constant.HoursStatus.UNKNOWN THEN 1
                   WHEN :sort = 'hours' THEN 0 END ASC,
              CASE WHEN :sort = 'capacity' THEN s.capacity END DESC,
              s.shelterId DESC
            """)
    List<Shelter> findAllShelter(@Param("regionId") Long regionId, @Param("shelterType") ShelterType shelterType,
                                 @Param("keyword") String keyword, @Param("sort") String sort,
                                 @Param("closure") boolean closure, Pageable pageable);

    /** 위 목록과 같은 조건에 맞는 쉼터 수 (쪽 넘김의 "전체 몇 곳") */
    @Query("""
            SELECT COUNT(s)
            FROM Shelter s
            WHERE (:regionId IS NULL OR s.region.regionId = :regionId)
              AND (:shelterType IS NULL OR s.shelterType = :shelterType)
              AND (:keyword IS NULL OR s.shelterName LIKE CONCAT('%', :keyword, '%') OR s.address LIKE CONCAT('%', :keyword, '%'))
              AND (:closure = FALSE OR EXISTS (SELECT 1 FROM ShelterSchedule sc
                                               WHERE sc.shelter = s AND sc.current = TRUE
                                                 AND (sc.evidenceText LIKE '[비고에 휴관·미운영]%' OR sc.evidenceText LIKE '[쉬는 날 %')))
            """)
    long countShelter(@Param("regionId") Long regionId, @Param("shelterType") ShelterType shelterType, @Param("keyword") String keyword,
                      @Param("closure") boolean closure);

    /** 관리자 지도: 쓰고 있는 쉼터 전부 (종류가 null 이면 무더위·한파 모두) */
    @Query("""
            SELECT s
            FROM Shelter s
            JOIN FETCH s.region
            WHERE s.active = true
              AND (:shelterType IS NULL OR s.shelterType = :shelterType)
            """)
    List<Shelter> findActiveForMap(@Param("shelterType") ShelterType shelterType);

    // ── 관리자 지표 ──
    long countByActiveTrue();

    long countByActiveTrueAndShelterType(ShelterType shelterType);

    long countByActiveTrueAndEligibilityCode(EligibilityCode eligibilityCode);

    long countByActiveTrueAndHoursStatusNot(HoursStatus hoursStatus);
}
