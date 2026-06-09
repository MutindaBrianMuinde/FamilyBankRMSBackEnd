package co.ke.emtechhousee.emtr.MailComponent;

import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import jakarta.mail.MessagingException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
@Slf4j

@RestController
@RequestMapping("/api/v1/mail")
public class MailController {
    private final MailService mailService;
    public MailController(MailService mailService) {
        this.mailService = mailService;
    }
    @PostMapping("/send-mail")
public void sendMail(@RequestParam String to, @RequestParam NotificationType notificationType, @RequestParam String bodyContent) throws MessagingException, IOException {
        log.warn("Send mail to {}", to);
        mailService.sendEmail(to, notificationType, bodyContent,Boolean.TRUE);
    }

}
