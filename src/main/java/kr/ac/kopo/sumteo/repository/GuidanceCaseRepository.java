package kr.ac.kopo.sumteo.repository;

import org.springframework.data.jpa.repository.Modifying;
import jakarta.persistence.LockModeType;
import kr.ac.kopo.sumteo.constant.CaseStatus;
import kr.ac.kopo.sumteo.constant.RiskType;
import kr.ac.kopo.sumteo.domain.GuidanceCase;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface GuidanceCaseRepository extends JpaRepository<GuidanceCase, Long> {

    /**
     * 안내 1건을 "잠그고" 읽는다 (SELECT ... FOR UPDATE).
     * 스케줄러(2차 알림)와 부모님의 링크 열람이 같은 안내를 동시에 건드릴 수 있어서,
     * 한쪽이 끝날 때까지 다른 쪽을 기다리게 한다. 트랜잭션이 끝나면 잠금이 풀린다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT gc FROM GuidanceCase gc WHERE gc.caseId = :caseId")
    Optional<GuidanceCase> findByIdForUpdate(@Param("caseId") Long caseId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT gc FROM GuidanceCase gc WHERE gc.webTokenHash = :hash")
    Optional<GuidanceCase> findByWebTokenHashForUpdate(@Param("hash") String hash);

    Optional<GuidanceCase> findByWebTokenHash(String webTokenHash);

    // ── 안내 만들기 전 확인 (F6) ──
    boolean existsByElder_ElderIdAndRiskEvent_RiskEventIdAndRegionRevision(Long elderId, Long riskEventId, Integer regionRevision);

    /** 같은 종류의 다른 특보로 이미 진행 중인 안내가 있는가 */
    @Query("""
            SELECT COUNT(gc) > 0
            FROM GuidanceCase gc
            JOIN gc.riskEvent ev
            WHERE gc.elder.elderId = :elderId
              AND gc.caseStatus <> kr.ac.kopo.sumteo.constant.CaseStatus.CLOSED
              AND ev.status = kr.ac.kopo.sumteo.constant.RiskStatus.ACTIVE
              AND ev.riskType = :riskType
            """)
    boolean existsOpenCaseOfType(@Param("elderId") Long elderId, @Param("riskType") RiskType riskType);

    // ── 진행 중인 안내 찾기 ──
    List<GuidanceCase> findByRiskEvent_RiskEventIdAndCaseStatusNot(Long riskEventId, CaseStatus caseStatus);

    List<GuidanceCase> findByElder_ElderIdAndCaseStatusNot(Long elderId, CaseStatus caseStatus);

    /**
     * 규칙 4 — 2차 알림 대상: 문자 접수(SENT) 후 기준 시각이 지났고 · 안 열었고 · 2차를 보낸 적 없고 ·
     * 특보가 발효 중이고 · 문자 동의가 유지된 안내의 번호.
     */
    @Query("""
            SELECT gc.caseId
            FROM GuidanceCase gc
            JOIN gc.riskEvent ev
            JOIN gc.elder e
            WHERE gc.caseStatus = kr.ac.kopo.sumteo.constant.CaseStatus.SENT
              AND gc.sentAt <= :sentBefore
              AND gc.openedAt IS NULL
              AND gc.escalatedAt IS NULL
              AND ev.status = kr.ac.kopo.sumteo.constant.RiskStatus.ACTIVE
              AND e.consentSms = TRUE
            """)
    List<Long> findEscalationTargetIds(@Param("sentBefore") LocalDateTime sentBefore);

    /** 링크 유효 시간이 지난 진행 중 안내의 번호 */
    @Query("""
            SELECT gc.caseId
            FROM GuidanceCase gc
            WHERE gc.caseStatus <> kr.ac.kopo.sumteo.constant.CaseStatus.CLOSED
              AND gc.expiresAt IS NOT NULL
              AND gc.expiresAt < :now
            """)
    List<Long> findExpiredIds(@Param("now") LocalDateTime now);

    // ── 화면용 조회 ──
    /**
     * 안내 목록. guardianId 가 null 이면 전체(관리자), 있으면 그 보호자와 활성 연결된 부모님 것만.
     * 화면에 부모님·특보·지역 이름이 같이 나가므로 한 번에 읽어 온다 (JOIN FETCH).
     */
    @Query("""
            SELECT gc
            FROM GuidanceCase gc
            JOIN FETCH gc.elder e
            JOIN FETCH gc.riskEvent ev
            JOIN FETCH ev.region
            WHERE (:guardianId IS NULL
                   OR e.elderId IN (SELECT cl.elder.elderId FROM CareLink cl
                                    WHERE cl.guardian.userId = :guardianId
                                      AND cl.status = kr.ac.kopo.sumteo.constant.LinkStatus.ACTIVE))
            ORDER BY gc.caseId DESC
            """)
    List<GuidanceCase> findAllGuidanceCase(@Param("guardianId") Long guardianId, Pageable pageable);

    Optional<GuidanceCase> findFirstByElder_ElderIdOrderByCaseIdDesc(Long elderId);

    List<GuidanceCase> findTop5ByElder_ElderIdOrderByCaseIdDesc(Long elderId);

    // ── 관리자 지표 ──
    long countByRiskEvent_RiskEventId(Long riskEventId);

    long countByCaseStatus(CaseStatus caseStatus);

    long countBySentAtIsNotNull();

    long countByOpenedAtIsNotNull();

    // ── 계정 삭제 (AdminService.deleteUser) ──
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM GuidanceCase c WHERE c.elder.elderId IN :elderIds")
    int deleteByElderIds(@Param("elderIds") List<Long> elderIds);
}
