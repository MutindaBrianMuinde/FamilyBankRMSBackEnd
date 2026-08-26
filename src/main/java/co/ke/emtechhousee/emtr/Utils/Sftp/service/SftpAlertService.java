package co.ke.emtechhousee.emtr.Utils.Sftp.service;

import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.MailComponent.MailService;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.text.SimpleDateFormat;
import java.util.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class SftpAlertService {

    private final MailService mailService;
    private final UserRepository userRepository;

    public void sendFailureAlert(SourceLocation location, String reason) {
        sendFailureAlert(location.getCreatedByEmail(), location.getUpdatedByEmail(),
                location.getRemotePath(), reason);
    }

    public void sendFailureAlert(String createdBy, String updatedBy, String resourceName, String reason) {
        Set<String> emails = new HashSet<>();
        if (createdBy != null) resolveEmail(createdBy).ifPresent(emails::add);
        if (updatedBy != null) resolveEmail(updatedBy).ifPresent(emails::add);

        if (emails.isEmpty()) {
            log.warn("No emails found to send SFTP failure alert for resource: {}", resourceName);
            return;
        }

        Map<String, String> vars = new HashMap<>();
        vars.put("resourceName", resourceName);
        vars.put("reason", reason);
        vars.put("time", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()));

        for (String email : emails) {
            try {
                mailService.sendEmailFormatted(email,
                        NotificationType.SFTP_FAILURE.getSubject(),
                        NotificationType.SFTP_FAILURE.buildContent(vars),
                        NotificationType.SFTP_FAILURE);
                log.info("SFTP failure alert sent to {}", email);
            } catch (Exception e) {
                log.error("Failed to send SFTP failure alert to {}", email, e);
            }
        }
    }

    private Optional<String> resolveEmail(String nameOrEmail) {
        if (nameOrEmail == null) return Optional.empty();
        if (nameOrEmail.contains("@")) return Optional.of(nameOrEmail);
        return userRepository.findByEmail(nameOrEmail).map(User::getEmail);
    }
}
