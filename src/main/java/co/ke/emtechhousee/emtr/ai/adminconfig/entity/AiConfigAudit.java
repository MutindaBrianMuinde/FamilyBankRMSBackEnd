package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Audit trail for AI configuration changes (Section 10.12). Every config change is recorded
 * with actor, timestamp, and a human-readable before/after detail — asked for during bank
 * certification and cheap to add now.
 */
@Entity
@Table(name = "kb_config_audit")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiConfigAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(length = 150)
    private String actor;

    @Column(length = 200)
    private String action;

    @Column(columnDefinition = "text")
    private String detail;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }
}
