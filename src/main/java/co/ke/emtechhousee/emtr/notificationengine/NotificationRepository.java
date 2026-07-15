package co.ke.emtechhousee.emtr.notificationengine;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface NotificationRepository extends JpaRepository<NotificationEntity, Long> {
    List<NotificationEntity> findByInitiatedByOrderByNotificationTimeDesc(String initiatedBy);
}
