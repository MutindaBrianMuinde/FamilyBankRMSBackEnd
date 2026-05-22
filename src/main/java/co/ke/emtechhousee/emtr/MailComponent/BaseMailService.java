package co.ke.emtechhousee.emtr.MailComponent;


import co.ke.emtechhousee.emtr.MailComponent.enums.NotificationType;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.File;

@Slf4j
@Service
public abstract class BaseMailService  extends BaseEmailTemplate{

    @Autowired
    JavaMailSender mailSender;

    @Value("${spring.mail.sender}")
    private String fromEmail;

    @Value("${logo.url}")
    private String logoUrl;
    @Value("${company_logo_path}")
    private String company_logo_path;

    public void sendEmailFormated(String toEmail, String subject, String content,NotificationType notificationType) throws MessagingException {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true,"UTF-8");

        helper.setTo(toEmail);
        helper.setFrom(fromEmail);
        helper.setSubject(subject);
        String formattedEmail = String.format(
                BASE_TEMPLATE,
                subject,
                "cid:logoImage",
                buildContent(content, notificationType)
        );
        helper.setText(formattedEmail, true);

        try {
            ClassPathResource logo = new ClassPathResource(company_logo_path);

            if (logo.exists()) {
                helper.addInline("logoImage", logo);
            }
        } catch (Exception e) {
            log.warn("Logo attachment failed, continuing without it", e);
        }
        mailSender.send(message);


;
    }
    public abstract String buildContent(String message, NotificationType notificationType);

}
