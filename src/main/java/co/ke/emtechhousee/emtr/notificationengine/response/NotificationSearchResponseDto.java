package co.ke.emtechhousee.emtr.notificationengine.response;

import co.ke.emtechhousee.emtr.notificationengine.NotificationEntity;
import co.ke.emtechhousee.emtr.notificationengine.enums.ActionTypes;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;

import java.time.LocalDateTime;

public record NotificationSearchResponseDto(
        Long id,
        ActionTypes actionType,
        boolean readByThisUser,
        String permission,
        String entityId,
        LocalDateTime notificationTime,
        NotificationType notificationType,
        String message
//        Navigation navigation

) {

    public static NotificationSearchResponseDto fromEntityToDTO(NotificationEntity entity, String message) {
        return new NotificationSearchResponseDto(
                entity.getId(),
                entity.getActionType(),
                entity.isReadByThisUser(),
                entity.getPermission(),
                entity.getEntityId(),
                entity.getNotificationTime(),
                entity.getNotificationType(),
                message
        );
    }
}
