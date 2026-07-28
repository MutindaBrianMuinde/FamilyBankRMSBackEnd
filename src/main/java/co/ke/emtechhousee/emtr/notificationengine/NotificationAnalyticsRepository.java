package co.ke.emtechhousee.emtr.notificationengine;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface NotificationAnalyticsRepository extends JpaRepository<NotificationAnalytics, Long> {
//    Optional<NotificationAnalytics> findByUserId(Long userEmail);
}
