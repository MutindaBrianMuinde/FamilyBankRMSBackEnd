package co.ke.emtechhousee.emtr.Auditing.AuditTrail;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.User;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import static co.ke.emtechhousee.emtr.AuthenticationModule.Security.UserRequestContext.getCurrentUser;

@Slf4j
@Service
public class AuditTrailProvider {

    private final AuditTrailRepo auditTrailRepo;
    private final HttpServletRequest request;

    public AuditTrailProvider(AuditTrailRepo auditTrailRepo, HttpServletRequest request) {
        this.auditTrailRepo = auditTrailRepo;
        this.request = request;
    }

    /**
     * @param module : the module that is being involved e.g AUTHENTICATION,
     *               ATM_RECON, EQUITEL_AIRTIME, etc.
     * @param val:   A list of the message you want to be stored as the audit.
     *               e.g verifying transaction with rrn 44545567
     */
    public void log(String module, String serviceType, AuditEventType auditEventType, AuditEventStatus auditEventStatus, Map<String, Object> metadata, String... activity) {
        AuditTrail a = buildBase(module, serviceType, auditEventType, auditEventStatus, metadata, Arrays.stream(activity).map(str -> Objects.isNull(str) ? "" : str).collect(Collectors.joining(" ")));
        auditTrailRepo.save(a);
    }

    public void log(String module, AuditEventType auditEventType, AuditEventStatus auditEventStatus, Map<String, Object> metadata, String... activity) {
        AuditTrail a = buildBase(module, null, auditEventType, auditEventStatus, metadata, Arrays.stream(activity).map(str -> Objects.isNull(str) ? "" : str).collect(Collectors.joining(" ")));
        auditTrailRepo.save(a);
    }

    private AuditTrail buildBase(String moduleType, String serviceType, AuditEventType auditEventType, AuditEventStatus auditEventStatus, Map<String, Object> metadata, String activity) {
        AuditTrail a = new AuditTrail();
        a.setModuleType(moduleType);
        a.setServiceType(serviceType);
        a.setActivity(activity);
        a.setUserEmail(getCurrentUser());
        a.setMetadata(metadata);
        a.setAuditEventType(auditEventType);
        a.setAuditEventStatus(auditEventStatus);

        // user info
        Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication()).ifPresent(auth -> {
            if (auth.getPrincipal() instanceof org.springframework.security.core.userdetails.UserDetails ud) {
                a.setUserEmail(ud.getUsername());
            } else {
                a.setUserEmail(String.valueOf(auth.getPrincipal()));
            }
        });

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

}
