package co.ke.emtechhousee.emtr.ReconEngine.models;


import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

@Entity
@RequiredArgsConstructor
@Table(
        name = "outstanding_variance_tracker",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_recon_date_gl_id",
                        columnNames = {"recon_date", "gl_maintenance_id"}
                )
        }
)
@Getter
@Setter
@Builder
@AllArgsConstructor
public class OutstandingVarianceTracker {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", foreignKey = @ForeignKey(name = "fk_glmaintenance_ovt"))
    private GlMaintenance glMaintenance;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", foreignKey = @ForeignKey(name = "fk_branch_ovt"))
    private ReconBranches branch;

    @Temporal(TemporalType.DATE)
    private Date reconDate;
    private BigDecimal totalSourceCredits;
    private BigDecimal totalSourceDebits;
    private BigDecimal totalDestinationCredits;
    private BigDecimal totalDestinationDebits;
    private BigDecimal sourceClosingBalance;
    private BigDecimal destinationClosingBalance;
    private BigDecimal netVariance;

}
