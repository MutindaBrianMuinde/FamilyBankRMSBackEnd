package co.ke.emtechhousee.emtr.notificationengine;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface NotificationRepository extends JpaRepository<NotificationEntity, Long> {
    List<NotificationEntity> findByInitiatedByOrderByNotificationTimeDesc(String initiatedBy);
    List<NotificationEntity> findByPermissionInAndModuleIdIsNull(Collection<String> permissions);
    List<NotificationEntity> findByPermissionInAndModuleIdIn(Collection<String> permissions, Collection<Long> moduleIds);
}
