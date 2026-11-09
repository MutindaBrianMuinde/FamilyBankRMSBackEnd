package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services;

import co.ke.emtechhousee.emtr.MailComponent.BaseMailService;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReconScheduleMailSender {

    private static final NotificationType MAIL_TYPE = NotificationType.BRANCH_VARIANCE_ALERT;

    private final BaseMailService baseMailService;

    public void send(String to, String subject, String htmlFragment) {
        try {
            baseMailService.sendEmailFormatted(to, subject, htmlFragment, MAIL_TYPE);
        } catch (Exception e) {
            log.error("Could not send scheduled-recon email to {}", to, e);
        }
    }

    public void sendWithAttachment(String to, String subject, String htmlFragment, byte[] attachmentBytes, String fileName) {
        try {
            baseMailService.sendEmailFormattedWithAttachment(to, subject, htmlFragment, MAIL_TYPE, attachmentBytes, fileName);
        } catch (Exception e) {
            log.error("Could not send scheduled-recon email with attachment to {}", to, e);
        }
    }
}