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
    @OneToOne
    @JoinColumn(name = "module_type_id")
    private ModuleType moduleType;
    @Column(name = "summary_computation_tree", columnDefinition = "TEXT", nullable = false)
    private String summaryComputationTree;
    @Column(name = "custom_balances", columnDefinition = "TEXT")
    private String customBalances;
    @Column(name = "statuses", columnDefinition =  "TEXT")
    private String statuses;
    @Column(name = "balances", columnDefinition =  "TEXT")
    private String balances;
    private Boolean isActive;
    private String createdBy;
    private Date createdAt;
    private String updatedBy;
    private Date updatedAt;
}
