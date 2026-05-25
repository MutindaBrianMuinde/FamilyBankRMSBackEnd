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

import javax.activation.DataSource;
import javax.activation.FileDataSource;
import java.io.File;
import java.nio.file.Paths;

@Slf4j
@Service
public abstract class BaseMailService extends BaseEmailTemplate {

    @Autowired
    JavaMailSender mailSender;

    @Value("${spring.mail.sender}")
    private String fromEmail;

    @Value("${company_logo_path}")
    private String companyLogoPath;


    @Value("${logo.url}")
    private String logoUrl;


    public void sendEmailFormatted(String toEmail, String subject, String content, NotificationType notificationType) throws MessagingException {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

        helper.setTo(toEmail);
        helper.setFrom(fromEmail);
        helper.setSubject(subject);
        if (toEmail.endsWith("@emtechhouse.co.ke"))
        {        String formattedEmail = String.format(BASE_TEMPLATE,subject, logoUrl,buildContent(content,notificationType));
            helper.setText(formattedEmail, true);
        }else {
        helper.setText(
                String.format(BASE_TEMPLATE, subject, "cid:logoImage", buildContent(content, notificationType)),
                true
        );

        attachLogo(helper);
        }
        mailSender.send(message);
    }

    private void attachLogo(MimeMessageHelper helper) {
        try {
            File logo = resolveLogo();
            if (logo != null && logo.exists()) {
                helper.addInline("logoImage", logo);
                log.debug("Logo attached from: {}", logo.getAbsolutePath());
            } else {
                log.warn("Logo file not found at: {}", companyLogoPath);
            }
        } catch (Exception e) {
            log.warn("Logo attachment failed, sending without logo: {}", e.getMessage());
        }
    }

    private File resolveLogo() {
        if (companyLogoPath == null || companyLogoPath.isBlank()) return null;
        File file = new File(companyLogoPath);
        if (file.isAbsolute()) return file;
        return Paths.get(System.getProperty("user.dir"), companyLogoPath).toFile();
    }

    public abstract String buildContent(String message, NotificationType notificationType);
}