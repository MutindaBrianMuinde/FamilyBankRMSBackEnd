package co.ke.emtechhousee.emtr.MailComponent;

import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.core.io.ByteArrayResource;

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
    public void sendEmailFormattedList(Set<String> toEmails, String subject, String content, NotificationType notificationType) throws MessagingException {
       try {

       Set<String> internalEmails = toEmails.stream()
                .filter(e -> e.endsWith("@emtechhouse.co.ke"))
                .collect(Collectors.toSet());

        Set<String> externalEmails = toEmails.stream()
                .filter(e -> !e.endsWith("@emtechhouse.co.ke"))
                .collect(Collectors.toSet());

        List<MimeMessage> messages = new ArrayList<>();

//        if (!internalEmails.isEmpty()) {
//            MimeMessage message = mailSender.createMimeMessage();
//            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
//            helper.setTo(internalEmails.toArray(new String[0]));
//            helper.setFrom(fromEmail);
//            helper.setSubject(subject);
//            helper.setText(String.format(BASE_TEMPLATE, subject, logoUrl, buildContent(content, notificationType)), true);
//            messages.add(message);
//        }

        if (!externalEmails.isEmpty()) {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
//            helper.setTo(fromEmail);

            helper.setBcc(externalEmails.toArray(new String[0]));
            helper.setFrom(fromEmail);
            helper.setSubject(subject);
            helper.setText(
                    applyBankLinks(String.format(BASE_TEMPLATE, subject, "cid:logoImage", buildContent(content, notificationType))),
                    true
            );            attachLogo(helper);
            messages.add(message);
        }
        log.warn("sent list of emails");

        mailSender.send(messages.toArray(new MimeMessage[0]));
       }catch (Exception e){
log.error(e.getMessage());
       }
    }
    public void sendEmailFormatted(String toEmail, String subject, String content, NotificationType notificationType) throws MessagingException {
       try {

           MimeMessage message = mailSender.createMimeMessage();
           MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

           helper.setTo(toEmail);
           helper.setFrom(fromEmail);
           helper.setSubject(subject);
           if (toEmail.endsWith("@emtechhouse.co.ke")) {
               String formattedEmail = String.format(BASE_TEMPLATE, subject, logoUrl, buildContent(content, notificationType));
               helper.setText(formattedEmail, true);
           } else {

               helper.setText(
                       applyBankLinks(String.format(BASE_TEMPLATE, subject, "cid:logoImage", buildContent(content, notificationType))),
                       true
               );

               attachLogo(helper);
           }
           mailSender.send(message);
       }catch (Exception e){
log.error(e.getMessage());
       }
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


    public void sendEmailFormattedWithAttachment(String toEmail, String subject, String content, NotificationType notificationType, byte[] attachmentBytes, String fileName) throws MessagingException {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(toEmail);
            helper.setFrom(fromEmail);
            helper.setSubject(subject);
            if (toEmail.endsWith("@emtechhouse.co.ke")) {
                String formattedEmail = String.format(BASE_TEMPLATE, subject, logoUrl, buildContent(content, notificationType));
                helper.setText(formattedEmail, true);
            } else {
                helper.setText(
                        applyBankLinks(String.format(BASE_TEMPLATE, subject, "cid:logoImage", buildContent(content, notificationType))),
                        true
                );
                attachLogo(helper);
            }
            if (attachmentBytes != null && fileName != null && !fileName.isBlank()) {
                helper.addAttachment(fileName, new ByteArrayResource(attachmentBytes));
            }
            mailSender.send(message);
        } catch (Exception e) {
            log.error("Error sending email with attachment to {}: {}", toEmail, e.getMessage(), e);
        }
    }
}