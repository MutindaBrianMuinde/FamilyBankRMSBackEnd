package co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.time.LocalDateTime;

@Entity
@Table(name = "file_config") 
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FileConfig {
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", nullable = false, foreignKey = @ForeignKey(name = "fk_file_config_gl_maintenance"))
    private GlMaintenance glMaintenance;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "session_id",
         foreignKey = @ForeignKey(name = "fk_file_config_session"))
    private ModuleSession session;
    
    @Enumerated(EnumType.STRING)
    @Column(name = "file_type", length = 50, nullable = false)
    private FileType fileType;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", length = 50, nullable = false,columnDefinition = "VARCHAR(150)")
    private SourceType sourceType;
    
    @Column(name = "file_name", nullable = false)
    private String fileName;

    @Column(name = "file_has_date", nullable = false, columnDefinition = "boolean default true")
    private Boolean fileHasDate;
    
    @Column(name = "file_date_format", length = 100)
    private String fileDateFormat;
    
    @Column(name = "file_extension", length = 10, nullable = false)
    private String fileExtension;

    @Column(name = "multiple_balances", nullable = false, columnDefinition = "boolean default false")
    private Boolean multipleBalances;
      
    @Column(nullable = false)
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
    
    public enum FileType {
        CORE,
        THIRDPARTY,
        BRIDGE,
        SETTLEMENT,
        CHARGES,
        COMMISSIONS,
        FLOAT
    }
    
}