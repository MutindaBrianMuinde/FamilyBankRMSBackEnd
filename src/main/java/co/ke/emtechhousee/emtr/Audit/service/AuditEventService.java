package co.ke.emtechhousee.emtr.Audit.service;

import co.ke.emtechhousee.emtr.Audit.dto.AuditEventFilterRequest;
import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import co.ke.emtechhousee.emtr.Audit.model.AuditEvent;
import co.ke.emtechhousee.emtr.Audit.model.AuditFieldChange;
import co.ke.emtechhousee.emtr.Audit.repository.AuditEventRepository;
import co.ke.emtechhousee.emtr.Audit.repository.AuditEventSpecification;
import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.annotation.CustomAuthenticationToken;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditEventService {

    private final AuditEventRepository repository;

    public ApiResponse<?> getByDate(LocalDate date, int page, int size,
                                    String sortBy, String direction) {
        Instant start = date.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant end   = date.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        Page<AuditEvent> result = repository.findByDate(
                start, end, PageRequest.of(page, size, buildSort(sortBy, direction)));
        return ResponseBuilder.paged(result.map(AuditEventMapper::toDTO));
    }

    public ApiResponse<?> filter(AuditEventFilterRequest req) {
        Specification<AuditEvent> spec = AuditEventSpecification.fromFilter(req);
        Pageable pageable = PageRequest.of(
                req.getPage(), req.getSize(),
                buildSort(req.getSortBy(), req.getDirection()));
        return ResponseBuilder.paged(repository.findAll(spec, pageable)
                .map(AuditEventMapper::toDTO));
    }

    /**
     * Single unified method to log any audit event.
     *
     * @param category      audit category (required)
     * @param severity      event severity (required)
     * @param status        operation outcome (required)
     * @param eventType     machine-readable action code, e.g. "MATCHING_RULE_UPDATED" (required)
     * @param activity      human-readable description (required)
     * @param resource      resource type label, e.g. "MatchingRule" (optional)
     * @param resourceId    resource identifier (optional)
     * @param resourceName  resource display name (optional)
     * @param before        object state before the operation — if provided with after, auto-diffs (optional)
     * @param after         object state after the operation — if provided with before, auto-diffs (optional)
     * @param ignoreFields  field names to exclude from the diff, e.g. "updatedAt", "version" (optional)
     * @param metadata      any additional context key/values (optional)
     */
    public void log(AuditCategory category,
                    AuditSeverity severity,
                    AuditStatus status,
                    String eventType,
                    String activity,
                    String resource,
                    String resourceId,
                    String resourceName,
                    Object before,
                    Object after,
                    String[] ignoreFields,
                    Map<String, Object> metadata) {

        ActorContext actor = resolveActor();

        AuditEvent event = AuditEvent.builder()
                .category(category)
                .severity(severity)
                .status(status)
                .eventType(eventType)
                .activity(activity)
                .userEmail(actor.getEmail())
                .actorRole(actor.getRole())
                .resource(resource)
                .resourceId(resourceId)
                .resourceName(resourceName)
                .ipAddress(resolveIpAddress())
                .deviceId(resolveDeviceId())
                .metadata(metadata)
                .build();

        if (before != null && after != null) {
            List<AuditFieldChange> changes = AuditDiffUtil.diff(before, after, ignoreFields);
            if (!changes.isEmpty()) {
                event.setChangesList(changes);
            }
        }

        repository.save(event);
    }

    public void log(AuditCategory category,
                    AuditSeverity severity,
                    AuditStatus status,
                    String eventType,
                    String activity,
                    String resource,
                    String resourceId,
                    String resourceName,
                    Object before,
                    Object after,
                    Map<String, Object> metadata) {
        log(category, severity, status, eventType, activity,
            resource, resourceId, resourceName,
            before, after, null, metadata);
    }

    /**
     * Convenience overload without before/after (no diff).
     */
    public void log(AuditCategory category,
                    AuditSeverity severity,
                    AuditStatus status,
                    String eventType,
                    String activity,
                    String resource,
                    String resourceId,
                    String resourceName,
                    Map<String, Object> metadata) {
        log(category, severity, status, eventType, activity,
            resource, resourceId, resourceName,
            null, null, null, metadata);
    }

    /**
     * Minimal overload — just the essentials.
     */
    public void log(AuditCategory category,
                    AuditSeverity severity,
                    AuditStatus status,
                    String eventType,
                    String activity) {
        log(category, severity, status, eventType, activity,
            null, null, null,
            null, null, null, null);
    }

    // ==================== ACTOR RESOLUTION ====================

    ActorContext resolveActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth == null || !auth.isAuthenticated()
                || "anonymousUser".equals(auth.getPrincipal())) {
            return ActorContext.SYSTEM;
        }

        if (auth instanceof CustomAuthenticationToken token
                && token.getPrincipal() instanceof User user) {
            String email = user.getEmail();
            String role  = (user.getRoleConfig() != null)
                    ? user.getRoleConfig().getName()
                    : deriveRoleFromAuthorities(auth);
            return new ActorContext(email, role);
        }

        String email = auth.getName();
        String role  = deriveRoleFromAuthorities(auth);
        return new ActorContext(email, role);
    }

    private String deriveRoleFromAuthorities(Authentication auth) {
        return auth.getAuthorities().stream()
                .findFirst()
                .map(a -> a.getAuthority().replaceFirst("^ROLE_", ""))
                .orElse(null);
    }

    private String resolveIpAddress() {
        HttpServletRequest req = currentRequest();
        if (req == null) return "SYSTEM";
        String ip = req.getHeader("X-Forwarded-For");
        if (isBlank(ip)) ip = req.getHeader("Proxy-Client-IP");
        if (isBlank(ip)) ip = req.getRemoteAddr();
        return ip;
    }

    private String resolveDeviceId() {
        HttpServletRequest req = currentRequest();
        return req != null ? req.getHeader("User-Agent") : "SYSTEM";
    }

    private HttpServletRequest currentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        return (attrs instanceof ServletRequestAttributes sra) ? sra.getRequest() : null;
    }

    private Sort buildSort(String sortBy, String direction) {
        String field = (sortBy == null || sortBy.isBlank()) ? "timestamp" : sortBy;
        return "asc".equalsIgnoreCase(direction)
                ? Sort.by(field).ascending()
                : Sort.by(field).descending();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank() || "unknown".equalsIgnoreCase(s);
    }
}
