package co.ke.emtechhousee.emtr.Auditing.AuditTrail;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Utils.MapToJsonConverter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Data
@Entity
@Table(
        name = "audit_trail",
        indexes = {
                @Index(name = "idx_user_email", columnList = "userEmail"),
                @Index(name = "idx_timestamp", columnList = "timestamp"),
                @Index(name = "idx_module_type", columnList = "moduleType"),
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AuditTrail {
    @Id
    @GeneratedValue
    @JsonIgnore
    private UUID id;

    @Column(nullable = false, updatable = false)
    private Timestamp timestamp  = new Timestamp(System.currentTimeMillis());
    private Long userId;
    @Column(nullable = false)
    private String userEmail;

    @Column(nullable = false)
    private String moduleType;

    private String serviceType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AuditEventType auditEventType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AuditEventStatus auditEventStatus;

    @Lob
    private String activity; // e.g initiate Recon
    @Convert(converter = MapToJsonConverter.class)
    @Column(columnDefinition = "TEXT")
    private Map<String, Object> metadata; //e.g { "fromAccount": "12345678", "toAccount": "87654321" } or {"createdBy":"example@gmail.com"},

    @Column(nullable = false)
    private String ipAddress;
    @Column(nullable = false)
    private String deviceId;
    @Column(nullable = false)
    private String httpMethod;
    @Column(nullable = false)
    private String endpoint;
}
