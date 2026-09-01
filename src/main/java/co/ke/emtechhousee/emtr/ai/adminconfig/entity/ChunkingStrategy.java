package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A named, reusable chunking strategy (Section 10.x). Where {@link IndexProfile} used to
 * carry chunking configuration inline, a strategy is now a first-class, named entity so it
 * can be authored once and referenced by many {@link RagProfile}s.
 *
 * <p>The {@code type} follows the same vocabulary the chunk-preview endpoint understands:
 * {@code HEADING | FIXED_LENGTH | DELIMITER | RECURSIVE | REGEX}. Type-specific parameters
 * (size/overlap, heading level, regex, delimiter, ...) are stored as a JSON blob in
 * {@code params} so new knobs never require a schema change.
 */
@Entity
@Table(name = "kb_chunking_strategy")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChunkingStrategy {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 1000)
    private String description;

    /** HEADING | FIXED_LENGTH | DELIMITER | RECURSIVE | REGEX */
    @Column(nullable = false, length = 30)
    private String type;

    /** JSON blob of strategy parameters (size/overlap, heading level, regex, delimiter, ...). */
    @Column(columnDefinition = "text")
    private String params;

    @Column(name = "created_by", length = 150)
    private String createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (updatedAt == null) updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
