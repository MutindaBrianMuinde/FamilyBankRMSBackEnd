package co.ke.emtechhousee.emtr.notificationengine;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationRepository notificationRepository;

    @GetMapping("/{userId}")
    public ResponseEntity<List<NotificationEntity>> getNotifications(@PathVariable String userId) {
        return ResponseEntity.ok(notificationRepository.findByInitiatedByOrderByNotificationTimeDesc(userId));
    }
}
