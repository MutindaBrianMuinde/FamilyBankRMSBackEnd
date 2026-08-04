package co.ke.emtechhousee.emtr.Summary.Models;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;

import java.util.Date;

@AllArgsConstructor
@NoArgsConstructor
@Data
@Entity
@Table(name = "summary_config")
@Builder
public class SummaryConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne
    @JoinColumn(name = "module_type_id")
    private ModuleType moduleType;
    @Column(name = "summary_computation_tree", columnDefinition = "TEXT", nullable = false)
    private String summaryComputationTree;
    @Column(name = "custom_balances", columnDefinition = "TEXT")
    private String customBalances;
    @Column(name = "statuses", columnDefinition =  "TEXT")
    private String statuses;
    @Column(name = "movement_section", columnDefinition = "TEXT")
    private String movementSection;
    @Column(name = "balances", columnDefinition =  "TEXT")
    private String balances;
    @Column(name = "submission_source")
    private String submissionSource;
    @Column(name = "summary_scope")
    private String summaryScope;
    @Column(name = "branch_mode")
    private String branchMode;
    @Column(name = "gl_maintenance_id")
    private Long glMaintenanceId;
    @Column(name = "gl_maintenance_ids", columnDefinition = "TEXT")
    private String glMaintenanceIds;
    @Column(name = "header_config", columnDefinition = "TEXT")
    private String headerConfig;
    @Column(name = "header_orientation")
    private String headerOrientation;
    private Boolean isActive;
    private String createdBy;
    private Date createdAt;
    private String updatedBy;
    private Date updatedAt;
}
