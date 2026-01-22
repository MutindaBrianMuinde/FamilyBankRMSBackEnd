package co.ke.emtechhousee.emtr.MailComponent.records;

import co.ke.emtechhousee.emtr.MailComponent.enums.NotificationType;

public interface NotificationEvent {
    NotificationType getNotificationType();
    String getEmails();
}
