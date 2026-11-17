package co.ke.emtechhousee.emtr.Auditing.AuditTrail;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditFileGranularity;
import co.ke.emtechhousee.emtr.Auth.User.User;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;


import static co.ke.emtechhousee.emtr.Auth.AuthenticationModule.Security.UserRequestContext.getCurrentUser;

@Slf4j
@Service
public class AuditTrailProvider {

    private final AuditTrailRepo auditTrailRepo;
    private final HttpServletRequest request;
    @Value("${audit.log.time.path}")
    private Path pathToLogFiles;
    @Value("${audit.log.interval}")
    private AuditFileGranularity auditFileGranularity;

    public AuditTrailProvider(AuditTrailRepo auditTrailRepo, HttpServletRequest request) {
        this.auditTrailRepo = auditTrailRepo;
        this.request = request;
    }

    /**
     * @param module : the module that is being involved e.g AUTHENTICATION,
     *               ATM_RECON, EQUITEL_AIRTIME, etc.
     *               e.g verifying transaction with rrn 44545567
     */
    public void log(String module, String serviceType, AuditEventType auditEventType, AuditEventStatus auditEventStatus, Map<String, Object> metadata, String... activity) {
        AuditTrail a = buildBase(module, serviceType, auditEventType, auditEventStatus, metadata, Arrays.stream(activity).map(str -> Objects.isNull(str) ? "" : str).collect(Collectors.joining(" ")));
        auditTrailRepo.save(a);
    }


    public void log(String module, AuditEventType auditEventType, AuditEventStatus auditEventStatus, Map<String, Object> metadata, String... activity) {

        AuditTrail a = buildBase(module, null, auditEventType, auditEventStatus, metadata, Arrays.stream(activity).map(str -> Objects.isNull(str) ? "" : str).collect(Collectors.joining(" ")));

        auditTrailRepo.save(a);
        saveLogsFile(a);


    }
    @Async("auditExecutor")
public void saveLogsFile(AuditTrail a){
    try {
        BufferedWriter writer = Files.newBufferedWriter(determineFileToWrite(a.getTimestamp().toLocalDateTime(),
                auditFileGranularity, pathToLogFiles), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        String logs = String.join("\t", nullSafe(maskEmail(a.getUserEmail())), nullSafe(a.getActivity()), nullSafe(a.getEndpoint()),
                nullSafe(a.getModuleType()), nullSafe(a.getServiceType()), nullSafe(a.getEventType()), nullSafe(a.getStatus()),
                nullSafe(a.getIpAddress()), nullSafe(a.getDeviceId()), nullSafe(a.getHttpMethod()), nullSafe(a.getMetadata()));
        writer.write(logs);
        writer.newLine();
        writer.flush();
    } catch (IOException e) {
        log.error(String.valueOf(e));
    }
}


    private AuditTrail buildBase(String moduleType, String serviceType, AuditEventType auditEventType, AuditEventStatus auditEventStatus, Map<String, Object> metadata, String activity) {
        AuditTrail a = new AuditTrail();
        a.setModuleType(moduleType);
        a.setServiceType(serviceType);
        a.setActivity(activity);
        a.setUserEmail(getCurrentUser());
        a.setMetadata(metadata);
        a.setEventType(auditEventType);
        a.setStatus(auditEventStatus);

        // user info
        Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication()).ifPresent(auth -> {
            if (auth.getPrincipal() instanceof org.springframework.security.core.userdetails.UserDetails ud) {
                a.setUserEmail(ud.getUsername());
            } else {
                a.setUserEmail(String.valueOf(auth.getPrincipal()));
            }
        });

        // Guarantee a non-null actor. During application bootstrap (role/permission seeding) there
        // is no request context or authentication, so getCurrentUser() and the security context are
        // both empty. userEmail is NOT NULL in the schema, so fall back to a system sentinel — this
        // is what breaks first-boot on a fresh DB otherwise, and also avoids an NPE in maskEmail.
        if (a.getUserEmail() == null || a.getUserEmail().isBlank()) {
            a.setUserEmail("no-reply@emtechhouse.co.ke");
        }

        // request info
        a.setIpAddress(getClientIpAddress());
        a.setDeviceId(getDeviceId());
        a.setHttpMethod(getHttpMethod());
        a.setEndpoint(getEndpoint());

        return a;
    }


    // Helper methods (implement as needed)
    private String getClientIpAddress() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            HttpServletRequest request = attributes.getRequest();
            String ip = request.getHeader("X-Forwarded-For");
            if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
                ip = request.getHeader("Proxy-Client-IP");
            }
            if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
                ip = request.getHeader("WL-Proxy-Client-IP");
            }
            if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
                ip = request.getRemoteAddr();
            }
            return ip;
        }
        return "Unknown";
    }

    private String getHttpMethod() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attributes != null ? attributes.getRequest().getMethod() : "N/A";
    }

    private String getEndpoint() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attributes != null ? attributes.getRequest().getRequestURI() : "N/A";
    }

    private String getDeviceId() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attributes != null ? attributes.getRequest().getHeader("User-Agent") : "N/A";
    }

    private Long getUserIdFromAuthentication(Authentication authentication) {
        if (authentication.getPrincipal() instanceof User) {
            return ((User) authentication.getPrincipal()).getId();
        }
        return null;
    }

    private String maskEmail(String email) {
//        log.warn("Email current logged in as {}", email);
        Boolean realEmail = email.contains("@");
        String firstPart = realEmail ? email.split("@")[0] : "";
        String secondPart = realEmail ? email.split("@")[1] : "";
        int firstPartLength = firstPart.length();
        if (firstPartLength > 2) {
            return firstPart.substring(0, 2) + "***" + secondPart;

        } else if (firstPartLength > 1) {
            return firstPart.substring(0, 1) + "***" + secondPart;
        } else {
            return email;
        }
    }

    private Path determineFileToWrite(LocalDateTime auditTime,
                                      AuditFileGranularity granularity,
                                      Path logDir) {

        LocalDateTime truncated = truncateTime(auditTime, granularity);

        String fileTimestamp = truncated.format(
                DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
        );

        String fileName = "auditlog-" + granularity.name().toLowerCase()
                + "-" + fileTimestamp + ".log";

        return logDir.resolve(fileName);
    }


    private LocalDateTime truncateTime(LocalDateTime time, AuditFileGranularity granularity) {
        return switch (granularity) {
            case DAILY -> time.toLocalDate().atStartOfDay();
            case HOURLY -> time.truncatedTo(ChronoUnit.HOURS);
            case MINUTELY -> time.truncatedTo(ChronoUnit.MINUTES);
            case SECONDLY -> time.truncatedTo(ChronoUnit.SECONDS);
        };
    }

    private String nullSafe(Object value) {
        return value == null ? "null" : value.toString();
    }

}
