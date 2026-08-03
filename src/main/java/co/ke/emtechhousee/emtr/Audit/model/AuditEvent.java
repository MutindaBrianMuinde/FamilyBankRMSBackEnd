package co.ke.emtechhousee.emtr.Audit.model;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import co.ke.emtechhousee.emtr.Utils.MapToJsonConverter;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Core audit event entity.
 *
 * Column layout mirrors the frontend AuditData interface field-for-field so
 * the API response maps cleanly without extra transformation.
 *
 * Table: audit_events  (separate from the legacy audit_trail table)
 */
@Data
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(
    name = "audit_events",
    indexes = {
        @Index(name = "idx_ae_timestamp",    columnList = "timestamp"),
        @Index(name = "idx_ae_category",     columnList = "category"),
        @Index(name = "idx_ae_severity",     columnList = "severity"),
        @Index(name = "idx_ae_status",       columnList = "status"),
        @Index(name = "idx_ae_user_email",   columnList = "userEmail"),
        @Index(name = "idx_ae_resource_id",  columnList = "resourceId")
    }
)
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    // when
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant timestamp;

    // Classification
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AuditCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AuditSeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AuditStatus status;

    /**
     * Machine-readable action code — e.g. RECON_MATCHED, USER_LOGIN.
     * Stored as plain String so new event types can be added without a
     * schema migration.
     */
    @Column(nullable = false, length = 64)
    private String eventType;

    // Human-readable description
    @Column(nullable = false, columnDefinition = "TEXT")
    private String activity;

    // Who
    @Column(nullable = false)
    private String userEmail;

    @Column(length = 64)
    private String actorRole;

    // What (resource being acted on)
    @Column(length = 64)
    private String resource;

    @Column(length = 128)
    private String resourceId;

    @Column(length = 128)
    private String resourceName;

    @Column(length = 64)
    private String ipAddress;

    /** User-Agent string of the client device. */
    @Column(columnDefinition = "TEXT")
    private String deviceId;

    // Change diff (JSON array of AuditFieldChange objects)
    @Column(columnDefinition = "TEXT")
    private String changes;   // stored as JSON; use getChangesAsList() helper

    // context
    @Convert(converter = MapToJsonConverter.class)
    @Column(columnDefinition = "TEXT")
    private Map<String, Object> metadata;

    // JSON changes deserializer
    @Transient
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     *  Returns null if no changes recorded.
     */
    public List<AuditFieldChange> getChangesAsList() {
        if (changes == null || changes.isBlank()) return null;
        try {
            return MAPPER.readValue(changes, new TypeReference<>() {});
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Convenience setter, accepts the typed list and serialises to JSON.
     */
    public void setChangesList(List<AuditFieldChange> list) {
        if (list == null || list.isEmpty()) {
            this.changes = null;
            return;
        }
        try {
            this.changes = MAPPER.writeValueAsString(list);
        } catch (Exception e) {
            this.changes = null;
        }
    }
}
