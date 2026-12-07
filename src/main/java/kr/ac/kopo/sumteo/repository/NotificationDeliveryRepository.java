package kr.ac.kopo.sumteo.repository;

import org.springframework.data.jpa.repository.Modifying;
import jakarta.persistence.LockModeType;
import kr.ac.kopo.sumteo.constant.DeliveryStatus;
import kr.ac.kopo.sumteo.constant.NotificationType;
import kr.ac.kopo.sumteo.constant.RecipientType;
import kr.ac.kopo.sumteo.domain.NotificationDelivery;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery, Long> {

    /** 같은 열쇠의 알림을 이미 만들었는가 (규칙 7) */
    boolean existsByIdempotencyKey(String idempotencyKey);

    /** 발송 1건을 잠그고 읽는다 — 스케줄러의 자동 재시도와 관리자의 수동 재시도가 같은 건을 동시에 보내지 않게 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM NotificationDelivery d WHERE d.notificationId = :notificationId")
    Optional<NotificationDelivery> findByIdForUpdate(@Param("notificationId") Long notificationId);

    /** 안내 1건의 발송 중 특정 상태인 것 (대기 중인 것을 취소할 때) */
    List<NotificationDelivery> findByGuidanceCase_CaseIdAndStatusIn(Long caseId, Collection<DeliveryStatus> statuses);

    /** 보호자 1명(연결 1건) 몫의 발송 중 특정 상태인 것 */
    List<NotificationDelivery> findByCareLink_CareLinkIdAndStatusIn(Long careLinkId, Collection<DeliveryStatus> statuses);

    boolean existsByGuidanceCase_CaseIdAndRecipientTypeAndNotificationTypeAndStatus(
            Long caseId, RecipientType recipientType, NotificationType notificationType, DeliveryStatus status);

    /**
     * 자동 재시도 대상(규칙 2): 실패(FAILED)했고 시도 횟수가 아직 남은 발송의 번호.
     * UNKNOWN(결과 불명)은 넣지 않는다 — 실제로 갔을 수도 있어서 다시 보내면 두 번 갈 수 있다.
     */
    @Query("""
            SELECT d.notificationId
            FROM NotificationDelivery d
            WHERE d.status = kr.ac.kopo.sumteo.constant.DeliveryStatus.FAILED
              AND (SELECT COUNT(a) FROM NotificationAttempt a WHERE a.notificationId = d.notificationId) < :maxAttempts
            ORDER BY d.notificationId
            """)
    List<Long> findRetryTargetIds(@Param("maxAttempts") long maxAttempts, Pageable pageable);

    /**
     * "보내는 중(SENDING)"인 채로 멈춘 발송의 번호: 마지막 시도를 시작한 지 오래됐는데 결과가 기록되지 않은 것.
     * 보내는 도중 서버가 꺼지면 이렇게 남는다. 갔는지 알 수 없으므로 결과 불명(UNKNOWN)으로 정리한다 (규칙 2).
     */
    @Query("""
            SELECT d.notificationId
            FROM NotificationDelivery d
            WHERE d.status = kr.ac.kopo.sumteo.constant.DeliveryStatus.SENDING
              AND NOT EXISTS (SELECT a.attemptId FROM NotificationAttempt a
                              WHERE a.notificationId = d.notificationId AND a.startedAt > :startedBefore)
            """)
    List<Long> findStuckSendingIds(@Param("startedBefore") LocalDateTime startedBefore);

    // ── 화면용 조회 ──
    List<NotificationDelivery> findByGuidanceCase_CaseIdOrderByNotificationId(Long caseId);

    Optional<NotificationDelivery> findFirstByGuidanceCase_CaseIdAndRecipientTypeAndNotificationTypeOrderByNotificationIdDesc(
            Long caseId, RecipientType recipientType, NotificationType notificationType);

    /** 발송 목록. 조건이 null 이면 그 조건은 무시한다. guardianId 가 null 이면 전체(관리자) */
    @Query("""
            SELECT d
            FROM NotificationDelivery d
            JOIN FETCH d.elder e
            WHERE (:guardianId IS NULL
                   OR e.elderId IN (SELECT cl.elder.elderId FROM CareLink cl
                                    WHERE cl.guardian.userId = :guardianId
                                      AND cl.status = kr.ac.kopo.sumteo.constant.LinkStatus.ACTIVE))
              AND (:caseId IS NULL OR d.guidanceCase.caseId = :caseId)
              AND (:status IS NULL OR d.status = :status)
              AND (:recipientType IS NULL OR d.recipientType = :recipientType)
              AND (:fromAt IS NULL OR d.createdAt >= :fromAt)
              AND (:toAt IS NULL OR d.createdAt < :toAt)
            ORDER BY d.notificationId DESC
            """)
    List<NotificationDelivery> findAllNotification(@Param("guardianId") Long guardianId, @Param("caseId") Long caseId,
                                                   @Param("status") DeliveryStatus status,
                                                   @Param("recipientType") RecipientType recipientType,
                                                   @Param("fromAt") LocalDateTime fromAt, @Param("toAt") LocalDateTime toAt,
                                                   Pageable pageable);

    // ── 관리자 지표 ──
    boolean existsByCareLink_CareLinkId(Long careLinkId);

    long countByStatus(DeliveryStatus status);

    long countByNotificationType(NotificationType notificationType);

    // ── 계정 삭제 (AdminService.deleteUser) ──
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM NotificationDelivery d WHERE d.elder.elderId IN :elderIds")
    int deleteByElderIds(@Param("elderIds") List<Long> elderIds);

    /** 그 보호자에게 간 알림만 지운다 (부모님은 다른 보호자가 있어 남는 경우) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM NotificationDelivery d WHERE d.careLink.careLinkId IN (SELECT l.careLinkId FROM CareLink l WHERE l.guardian.userId = :userId)")
    int deleteByGuardian(@Param("userId") Long userId);
}
