package co.ke.emtechhousee.emtr.notificationengine.requests;

import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;

public record NotificationRequest(
        NotificationType notificationType,
        String policyId
) {
}
