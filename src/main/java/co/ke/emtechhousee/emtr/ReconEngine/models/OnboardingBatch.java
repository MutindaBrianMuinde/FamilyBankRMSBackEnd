package co.ke.emtechhousee.emtr.ReconEngine.models;

import co.ke.emtechhousee.emtr.ReconEngine.enums.OnboardingStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.annotation.CreatedBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;


@Entity
@Table(name = "onboarding_batches",
       uniqueConstraints = @UniqueConstraint(
           name = "uk_onboarding_dedup",
           columnNames = {"file_hash", "module_type_id", "gl_maintenance_id"}))
@Getter
@Setter
public class OnboardingBatch {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String fileName;
    private String fileHash;
    @Lob
    @Column(name = "file_content")
    private byte[] fileContent;

    @Column(name = "content_type")
    private String contentType;
    
    @ManyToOne private ModuleType moduleType;
    @ManyToOne private GlMaintenance glMaintenance;
    private int totalRecords;
    private int expectedRowCount;     // rows seen in file, so you can spot a partial run
    private BigDecimal totalDebit;
    private BigDecimal totalCredit;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    @Enumerated(EnumType.STRING)
    private OnboardingStatus status;
    private String failureReason;
}