package co.ke.emtechhousee.emtr.notificationengine.response;

public record NotificationAnalyticsResponse(
        long total,
        long unread,
        long read,
        Boolean readByThisUser
) {
}
