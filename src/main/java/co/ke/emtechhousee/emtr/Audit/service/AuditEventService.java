package co.ke.emtechhousee.emtr.Audit.service;

import co.ke.emtechhousee.emtr.Audit.dto.AuditEventFilterRequest;
import co.ke.emtechhousee.emtr.Audit.dto.LogAuditEventRequest;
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
import java.util.stream.Collectors;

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

    public void log(LogAuditEventRequest req) {
        ActorContext actor = resolveActor();

        AuditEvent event = AuditEvent.builder()
                .category(req.getCategory())
                .severity(req.getSeverity())
                .status(req.getStatus())
                .eventType(req.getEventType())
                .activity(req.getActivity())
                .userEmail(req.getUserEmail() != null ? req.getUserEmail() : actor.getEmail())
                .actorRole(req.getActorRole()  != null ? req.getActorRole()  : actor.getRole())
                .resource(req.getResource())
                .resourceId(req.getResourceId())
                .resourceName(req.getResourceName())
                .ipAddress(resolveIpAddress())
                .deviceId(resolveDeviceId())
                .metadata(req.getMetadata())
                .build();

        if (req.getChanges() != null && !req.getChanges().isEmpty()) {
            List<AuditFieldChange> changes = req.getChanges().stream()
                    .map(c -> AuditFieldChange.builder()
                            .field(c.getField())
                            .before(c.getBefore())
                            .after(c.getAfter())
                            .build())
                    .collect(Collectors.toList());
            event.setChangesList(changes);
        }

        repository.save(event);
    }

    public void log(AuditEvent event) {
        ActorContext actor = resolveActor();
        if (event.getUserEmail() == null) event.setUserEmail(actor.getEmail());
        if (event.getActorRole()  == null) event.setActorRole(actor.getRole());
        if (event.getIpAddress()  == null) event.setIpAddress(resolveIpAddress());
        if (event.getDeviceId()   == null) event.setDeviceId(resolveDeviceId());
        repository.save(event);
    }
    /**
     * Logs a change event by automatically diffing {@code before} and {@code after}.
     *
     * The service calls {@link AuditDiffUtil#diff} to produce the change list —
     * callers just hand over the two object states and set the descriptive fields.
     *
     * @param before         the object state before the operation
     * @param after          the object state after the operation
     * @param ignoreFields   field names to exclude from the diff (e.g. "updatedAt")
     * @param category       audit category
     * @param severity       event severity
     * @param status         operation outcome
     * @param eventType      machine-readable action code (e.g. "MATCHING_RULE_UPDATED")
     * @param activity       human-readable description
     * @param resource       resource type label
     * @param resourceId     resource identifier
     * @param resourceName   resource display name
     * @param metadata       any additional context key/values
     */
    public void logDiff(Object before, Object after, String[] ignoreFields,
                        AuditCategory category, AuditSeverity severity, AuditStatus status,
                        String eventType, String activity,
                        String resource, String resourceId, String resourceName,
                        Map<String, Object> metadata) {

        List<AuditFieldChange> changes = AuditDiffUtil.diff(before, after, ignoreFields);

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

        if (!changes.isEmpty()) {
            event.setChangesList(changes);
        }

        repository.save(event);
    }

    public void logDiff(Object before, Object after,
                        AuditCategory category, AuditSeverity severity, AuditStatus status,
                        String eventType, String activity,
                        String resource, String resourceId, String resourceName,
                        Map<String, Object> metadata) {
        logDiff(before, after, null,
                category, severity, status,
                eventType, activity,
                resource, resourceId, resourceName,
                metadata);
    }

    ActorContext resolveActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth == null || !auth.isAuthenticated()
                || "anonymousUser".equals(auth.getPrincipal())) {
            return ActorContext.SYSTEM;
        }

        // Our custom token, principal is the full User entity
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
