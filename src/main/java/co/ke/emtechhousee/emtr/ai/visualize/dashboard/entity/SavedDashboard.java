package co.ke.emtechhousee.emtr.ai.visualize.dashboard.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A user-saved AI-generated dashboard. Per-user (Phase 1); the {@code specJson} column stores the full
 * {@code DashboardSpec} as JSON text — data is never stored, only tool references and mapping paths.
 */
@Entity
@Table(name = "ai_saved_dashboard", indexes = {
        @Index(name = "idx_saved_dashboard_user", columnList = "user_id, updated_at")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SavedDashboard {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, length = 150)
    private String userId;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(columnDefinition = "text")
    private String description;

    /** The full DashboardSpec serialized as JSON. */
    @Lob
    @Column(name = "spec_json", nullable = false)
    private String specJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "last_run_at")
    private LocalDateTime lastRunAt;

    /** Whether the user has pinned this dashboard as a favourite. */
    @Column(name = "is_favourite", nullable = false)
    private boolean favourite;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
