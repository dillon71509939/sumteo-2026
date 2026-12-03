package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.constant.LinkStatus;
import kr.ac.kopo.sumteo.domain.CareLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CareLinkRepository extends JpaRepository<CareLink, Long> {

    // 연관 필드로 찾기: Guardian_UserId = care_link.guardian_id, Elder_ElderId = care_link.elder_id
    boolean existsByGuardian_UserIdAndElder_ElderIdAndStatus(Long guardianId, Long elderId, LinkStatus status);

    Optional<CareLink> findByGuardian_UserIdAndElder_ElderId(Long guardianId, Long elderId);

    long countByElder_ElderIdAndStatus(Long elderId, LinkStatus status);

    /** 부모님의 활성 보호자들 (알림을 받을 사람) */
    List<CareLink> findByElder_ElderIdAndStatusOrderByCareLinkId(Long elderId, LinkStatus status);

    /** 내 연결 목록. 화면에 부모님·지역 이름이 같이 나가므로 한 번에 읽어 온다 (JOIN FETCH) */
    @Query("""
            SELECT cl
            FROM CareLink cl
            JOIN FETCH cl.elder e
            JOIN FETCH e.region
            WHERE cl.guardian.userId = :guardianId
            ORDER BY cl.careLinkId
            """)
    List<CareLink> findAllByGuardian(@Param("guardianId") Long guardianId);

    /** 관리자 화면: 활성이 아닌 연결 최근 30건 */
    List<CareLink> findTop30ByStatusOrderByCareLinkIdDesc(LinkStatus status);
}
