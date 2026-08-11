package co.ke.emtechhousee.emtr.notificationengine.config;

import co.ke.emtechhousee.emtr.MailComponent.BaseEmailTemplate;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

@Component
public class NotificationTypeInitializer {

    private final BankProperties bankProperties;

    public NotificationTypeInitializer(BankProperties bankProperties) {
        this.bankProperties = bankProperties;
    }

    @PostConstruct
    public void init() {
        NotificationType.setBankProperties(bankProperties);
        BaseEmailTemplate.setBankProperties(bankProperties);

    }
}