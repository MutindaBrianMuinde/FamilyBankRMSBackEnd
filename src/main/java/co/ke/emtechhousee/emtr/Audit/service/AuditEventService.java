package co.ke.emtechhousee.emtr.Audit.service;

import co.ke.emtechhousee.emtr.Audit.dto.AuditEventFilterRequest;
import co.ke.emtechhousee.emtr.Audit.dto.AuditEventResponseDTO;
import co.ke.emtechhousee.emtr.Audit.dto.LogAuditEventRequest;
import co.ke.emtechhousee.emtr.Audit.model.AuditEvent;
import co.ke.emtechhousee.emtr.Audit.model.AuditFieldChange;
import co.ke.emtechhousee.emtr.Audit.repository.AuditEventRepository;
import co.ke.emtechhousee.emtr.Audit.repository.AuditEventSpecification;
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
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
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

        Sort sort = buildSort(sortBy, direction);
        Page<AuditEvent> result = repository.findByDate(start, end,
                PageRequest.of(page, size, sort));

        return ResponseBuilder.paged(result.map(AuditEventMapper::toDTO));
    }

    public ApiResponse<?> filter(AuditEventFilterRequest req) {
        Specification<AuditEvent> spec = AuditEventSpecification.fromFilter(req);
        Sort     sort     = buildSort(req.getSortBy(), req.getDirection());
        Pageable pageable = PageRequest.of(req.getPage(), req.getSize(), sort);

        Page<AuditEvent> result = repository.findAll(spec, pageable);
        return ResponseBuilder.paged(result.map(AuditEventMapper::toDTO));
    }

    /**
     * Primary entry-point for other services to record an audit event.
     * Resolves userEmail / ipAddress / deviceId from the request context
     * when not explicitly supplied.
     */
    public void log(LogAuditEventRequest req) {
        AuditEvent event = AuditEvent.builder()
                .category(req.getCategory())
                .severity(req.getSeverity())
                .status(req.getStatus())
                .eventType(req.getEventType())
                .activity(req.getActivity())
                .userEmail(resolveUserEmail(req.getUserEmail()))
                .actorRole(req.getActorRole())
                .resource(req.getResource())
                .resourceId(req.getResourceId())
                .resourceName(req.getResourceName())
                .ipAddress(resolveIpAddress())
                .deviceId(resolveDeviceId())
                .metadata(req.getMetadata())
                .build();

        // serialise field changes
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

    /**
     * Convenience overload — accepts a pre-built AuditEvent directly.
     * Useful for callers that construct the entity themselves.
     */
    public void log(AuditEvent event) {
        if (event.getUserEmail() == null) {
            event.setUserEmail(resolveUserEmail(null));
        }
        if (event.getIpAddress() == null) {
            event.setIpAddress(resolveIpAddress());
        }
        if (event.getDeviceId() == null) {
            event.setDeviceId(resolveDeviceId());
        }
        repository.save(event);
    }

    private Sort buildSort(String sortBy, String direction) {
        String field = (sortBy == null || sortBy.isBlank()) ? "timestamp" : sortBy;
        return "asc".equalsIgnoreCase(direction)
                ? Sort.by(field).ascending()
                : Sort.by(field).descending();
    }

    private String resolveUserEmail(String explicit) {
        if (explicit != null && !explicit.isBlank()) return explicit;
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.isAuthenticated()) ? auth.getName() : "SYSTEM";
    }

    private String resolveIpAddress() {
        HttpServletRequest req = currentRequest();
        if (req == null) return "SYSTEM";
        String ip = req.getHeader("X-Forwarded-For");
        if (ip == null || ip.isBlank() || "unknown".equalsIgnoreCase(ip)) ip = req.getHeader("Proxy-Client-IP");
        if (ip == null || ip.isBlank() || "unknown".equalsIgnoreCase(ip)) ip = req.getRemoteAddr();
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
}
