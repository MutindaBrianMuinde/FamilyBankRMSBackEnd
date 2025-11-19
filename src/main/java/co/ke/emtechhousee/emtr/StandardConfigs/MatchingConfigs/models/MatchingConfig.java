package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "matching_config")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchingConfig {
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(name = "matching_config_name", nullable = false)
    private String matchingConfigName;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_a", nullable = false)
    private ColumnRole sourceA;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_b", nullable = false)
    private ColumnRole sourceB;
        
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", nullable = false, foreignKey = @ForeignKey(name = "fk_matching_config_gl_maintenance"))
    private GlMaintenance glMaintenance;
    
    @Column(name = "status", nullable = false)
    private Boolean status = true;
    
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
    
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
    
    @Column(name = "created_by", nullable = false)
    private String createdBy;
    
    @Column(name = "updated_by")
    private String updatedBy;
    
    @Column(name = "deleted_by")
    private String deletedBy;


    public enum ColumnRole {
        SOURCE,
        DESTINATION
    }


}