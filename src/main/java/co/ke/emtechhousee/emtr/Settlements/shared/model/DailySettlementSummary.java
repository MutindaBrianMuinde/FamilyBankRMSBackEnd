package co.ke.emtechhousee.emtr.Settlements.shared.model;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@ToString
@Entity
@Table(name = "sett_daily_summary",
        indexes = {
                @Index(name = "idx_sett_summary_gl_date", columnList = "gl_maintenance_id, settlement_date")
        },
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_sett_summary_gl_date",
                        columnNames = {"gl_maintenance_id", "settlement_date"})
        })
public class DailySettlementSummary {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Temporal(TemporalType.DATE)
    @Column(nullable = false, name = "settlement_date",
            columnDefinition = "date")
    private Date settlementDate;


    @Column(columnDefinition = "numeric(19,2)", name = "receive_sett")
    private BigDecimal receiveSett;

    @Column(columnDefinition = "numeric(19,2)", name = "excise_duty")
    private BigDecimal exciseDuty;

    @Column(columnDefinition = "numeric(19,2)", name = "commission")
    private BigDecimal commission;

    @Column(columnDefinition = "numeric(19,2)", name = "mkt_share")
    private BigDecimal mktShare;

    @Column(columnDefinition = "numeric(19,2)", name = "send_sett")
    private BigDecimal sendSett;

    @Column(columnDefinition = "numeric(19,2)", name = "loc_total")
    private BigDecimal locTotal;

    /** FX variance absorbed during settlement (within tolerance). Positive = gain, negative = loss. */
    @Column(columnDefinition = "numeric(19,2)", name = "fx_variance")
    private BigDecimal fxVariance;

    /** Variance recorded as a PENDING SETTLEMENT transaction (exceeds tolerance). */
    @Column(columnDefinition = "numeric(19,2)", name = "pending_variance")
    private BigDecimal pendingVariance;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id",
            foreignKey = @ForeignKey(name = "fk_imt_summary_gl_maintenance"),
            nullable = false)
    private GlMaintenance glMaintenance;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id",
            foreignKey = @ForeignKey(name = "fk_imt_summary_module_type"),
            nullable = false)
    private ModuleType moduleType;
}
