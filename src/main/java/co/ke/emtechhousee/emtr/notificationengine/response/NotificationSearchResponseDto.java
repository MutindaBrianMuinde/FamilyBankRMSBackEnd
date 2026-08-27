package co.ke.emtechhousee.emtr.notificationengine.response;
import co.ke.emtechhousee.emtr.notificationengine.NotificationEntity;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import java.time.LocalDateTime;
public record NotificationSearchResponseDto(
        Long id,
        String actionType,
        boolean readByThisUser,
        LocalDateTime notificationTime,
        NotificationType notificationType,
        String message,
        String navigation,
        String outcome,
        String entityId,
        String entityName,
        String initiatedBy
) {
    public static NotificationSearchResponseDto fromEntityToDTO(NotificationEntity entity) {
        return new NotificationSearchResponseDto(
                entity.getId(),
                entity.getActionType(),
                entity.isReadByThisUser(),
                entity.getNotificationTime(),
                entity.getNotificationType(),
                entity.getNotificationType().buildUiMessage(entity),
                entity.getNavigation(),
                entity.getOutcome(),
                entity.getEntityId(),
                entity.getEntityName(),
                entity.getInitiatedBy()
        );
    }
}