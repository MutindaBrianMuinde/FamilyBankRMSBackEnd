package co.ke.emtechhousee.emtr.notificationengine;

import co.ke.emtechhousee.emtr.notificationengine.response.NotificationSearchResponseDto;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationRepository notificationRepository;
private final NotificationService notificationService;
    @GetMapping("/{userId}")
    public ResponseEntity<List<NotificationEntity>> getNotifications(@PathVariable String userId) {
        return ResponseEntity.ok(notificationRepository.findByInitiatedByOrderByNotificationTimeDesc(userId));
    }

    @GetMapping("/searcn-notification-by-email")
    public ResponseEntity<Page<NotificationSearchResponseDto>> searchNotification(@RequestParam String email,
                                                                                  @RequestParam(defaultValue = "0") int pageNumber,
                                                                                  @RequestParam(defaultValue = "5") int pageSize) {
        return ResponseEntity.ok(notificationService.searchNotificationByUserId(email, PageRequest.of(pageNumber,pageSize)));
    }
    @GetMapping("/get-notification-by-id")
    public ResponseEntity<NotificationSearchResponseDto> getNotificationById(@RequestParam Long notificationId) {
        return ResponseEntity.ok(notificationService.getNotificationById(notificationId));
    }
}
