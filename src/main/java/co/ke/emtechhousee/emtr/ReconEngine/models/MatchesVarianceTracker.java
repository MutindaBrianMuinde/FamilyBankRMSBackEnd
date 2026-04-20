package co.ke.emtechhousee.emtr.ReconEngine.models;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;

import java.math.BigDecimal;
import java.util.Date;

@Entity
@RequiredArgsConstructor
@Table(name = "matches_variance_tracker")
@Data
@Builder
@AllArgsConstructor
public class MatchesVarianceTracker {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", foreignKey = @ForeignKey(name = "fk_glmaintenance"))
    private GlMaintenance glMaintenance;
    private Date reconDate;
    private BigDecimal totalCredits = BigDecimal.ZERO;
    private BigDecimal totalDebits = BigDecimal.ZERO;
    private BigDecimal variance = BigDecimal.ZERO;
}
