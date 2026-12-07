package kr.ac.kopo.sumteo.repository;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import kr.ac.kopo.sumteo.domain.NotificationAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NotificationAttemptRepository extends JpaRepository<NotificationAttempt, Long> {

    long countByNotificationId(Long notificationId);

    Optional<NotificationAttempt> findFirstByNotificationIdOrderByAttemptNoDesc(Long notificationId);

    List<NotificationAttempt> findByNotificationIdOrderByAttemptNo(Long notificationId);

    // ── 계정 삭제 (AdminService.deleteUser) ──
    /** 그 부모님들에게 딸린 발송의 시도 기록을 지운다 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM NotificationAttempt a WHERE a.notificationId IN (SELECT d.notificationId FROM NotificationDelivery d WHERE d.elder.elderId IN :elderIds)")
    int deleteByElderIds(@Param("elderIds") List<Long> elderIds);

    /** 그 보호자에게 간 알림의 시도 기록을 지운다 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM NotificationAttempt a WHERE a.notificationId IN (SELECT d.notificationId FROM NotificationDelivery d WHERE d.careLink.guardian.userId = :userId)")
    int deleteByGuardian(@Param("userId") Long userId);
}
