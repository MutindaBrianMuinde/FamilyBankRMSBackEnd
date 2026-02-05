package co.ke.emtechhousee.emtr.MailComponent;


import co.ke.emtechhousee.emtr.MailComponent.enums.NotificationType;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public abstract class BaseMailService  extends BaseEmailTemplate{

    @Autowired
    JavaMailSender mailSender;

    @Value("${spring.mail.sender}")
    private String fromEmail;

    @Value("${logo.url}")
    private String logoUrl;

    public void sendEmailFormated(String toEmail, String subject, String content,NotificationType notificationType) throws MessagingException {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true,"UTF-8");

        helper.setTo(toEmail);
        helper.setFrom(fromEmail);
        helper.setSubject(subject);
        String formattedEmail = String.format(BASE_TEMPLATE,subject, logoUrl,buildContent(content,notificationType));
        helper.setText(formattedEmail, true);
        mailSender.send(message);

    }
    public abstract String buildContent(String message, NotificationType notificationType);

}
