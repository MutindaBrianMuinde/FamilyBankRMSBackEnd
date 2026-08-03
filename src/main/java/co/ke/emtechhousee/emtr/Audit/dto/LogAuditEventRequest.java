package co.ke.emtechhousee.emtr.Audit.dto;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;
import java.util.Map;


@Data
public class LogAuditEventRequest {

    @NotNull
    private AuditCategory category;

    @NotNull
    private AuditSeverity severity;

    @NotNull
    private AuditStatus status;

    @NotBlank
    private String eventType;

    @NotBlank
    private String activity;

    private String userEmail;
    private String actorRole;

    // What
    private String resource;
    private String resourceId;
    private String resourceName;

    // Change diff
    private List<AuditFieldChangeDTO> changes;

    // Extra context
    private Map<String, Object> metadata;
}
