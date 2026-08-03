package co.ke.emtechhousee.emtr.Audit.dto;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * API response DTO for a single audit event.
 *
 * Field names are intentionally identical to the frontend AuditData interface
 * so the Angular component can bind directly without any mapping layer.
 *
 * Null fields are omitted from the JSON payload (@JsonInclude.NON_NULL).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AuditEventResponseDTO {

    private UUID   id;
    private Instant timestamp;

    // classification
    private AuditCategory category;
    private AuditSeverity severity;
    private AuditStatus   status;
    private String        eventType;

    // description
    private String activity;

    // who
    private String userEmail;
    private String actorRole;

    // what
    private String resource;
    private String resourceId;
    private String resourceName;

    // where / how
    private String ipAddress;
    private String deviceId;

    // change diff — null when no fields changed
    private List<AuditFieldChangeDTO> changes;

    // context
    private Map<String, Object> metadata;
}
