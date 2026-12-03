package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.domain.NotificationAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NotificationAttemptRepository extends JpaRepository<NotificationAttempt, Long> {

    long countByNotificationId(Long notificationId);

    Optional<NotificationAttempt> findFirstByNotificationIdOrderByAttemptNoDesc(Long notificationId);

    List<NotificationAttempt> findByNotificationIdOrderByAttemptNo(Long notificationId);
}
