package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.models;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.util.Date;

@Entity
@Table(
        name = "serial_tracker",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = {"module_type_id", "session_id", "recon_date"})
        }
)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SerialTracker {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String boundaryTranId;

    private BigDecimal closingRunningBalance;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_psb_module_type"))
    private ModuleType moduleType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_psb_session"))
    private ModuleSession session;

    @Temporal(TemporalType.DATE)
    private Date reconDate;
    @Enumerated(EnumType.STRING)
    private Tracer tracer;

    public enum Tracer {
        SETTLEMENT,
        FALLBACK
    }
}