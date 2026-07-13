package co.ke.emtechhousee.emtr.notificationengine.requests;

import co.ke.emtechhousee.emtr.notificationengine.enums.ActionTypes;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationChannel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public abstract class BaseNotificationRequest {
    private NotificationChannel channel;
    private String permissionName;
    private String actionType;
}