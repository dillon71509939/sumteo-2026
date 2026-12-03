package kr.ac.kopo.sumteo.repository;

import jakarta.persistence.LockModeType;
import kr.ac.kopo.sumteo.domain.Region;
import kr.ac.kopo.sumteo.dto.region.FindAllRegionResponseDto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RegionRepository extends JpaRepository<Region, Long> {

    // 인천광역시(parent 없음)를 맨 위에, 그 아래 군·구를 이름순으로
    @Query("""
            SELECT new kr.ac.kopo.sumteo.dto.region.FindAllRegionResponseDto(
                       r.regionId, p.regionId, r.regionCode, r.regionName, r.kmaAreaCode, r.airStationId)
            FROM Region r
            LEFT JOIN r.parent p
            ORDER BY CASE WHEN p IS NULL THEN 0 ELSE 1 END, r.regionName
            """)
    List<FindAllRegionResponseDto> findAllRegion();

    /**
     * 지역 1행을 잠그고 읽는다 (SELECT … FOR UPDATE).
     * 특보 판정(F5)이 쓴다 — 같은 지역의 특보가 동시에 두 번 들어와도 한 줄로 서서 차례로 판정되게 한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Region r WHERE r.regionId = :regionId")
    Optional<Region> findByIdForUpdate(@Param("regionId") Long regionId);

    /** 군·구만 (쉼터 주소에서 지역을 찾을 때) */
    List<Region> findByParentIsNotNull();

    /** 기상청 특보구역 코드가 있는 지역 (특보 조회 대상) */
    List<Region> findByKmaAreaCodeIsNotNull();

    /** 대기질 측정소가 정해진 지역 (미세먼지 조회 대상) */
    List<Region> findByAirStationIdIsNotNull();
}
