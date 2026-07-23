package co.ke.emtechhousee.emtr.notificationengine;

import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface NotificationRepository extends JpaRepository<NotificationEntity, Long> {
    List<NotificationEntity> findByInitiatedByAndNotificationTypeOrderByNotificationTimeDesc(String initiatedBy, NotificationType notificationType);

    List<NotificationEntity> findByPermissionInAndModuleIdIsNullOrderByNotificationTimeDesc(
            Collection<String> permissions);

    List<NotificationEntity> findByPermissionInAndModuleIdInOrderByNotificationTimeDesc(
            Collection<String> permissions, Collection<Long> moduleIds);
}
