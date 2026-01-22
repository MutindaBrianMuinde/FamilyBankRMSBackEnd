package co.ke.emtechhousee.emtr.MailComponent;

import jakarta.mail.MessagingException;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;

@RestController
@RequestMapping("mail")
public class MailController {
    private final MailService mailService;
    public MailController(MailService mailService) {
        this.mailService = mailService;
    }
    @PostMapping("/send-mail")
public void sendMail(@RequestParam String to, @RequestParam String subject, @RequestParam String bodyContent) throws MessagingException, IOException {
        mailService.sendEmail(to, subject, bodyContent,Boolean.TRUE);
    }

}
