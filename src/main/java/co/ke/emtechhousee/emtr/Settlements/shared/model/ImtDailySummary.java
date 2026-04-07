package co.ke.emtechhousee.emtr.Settlements.shared.model;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

/**
 * One lump-sum row per settlement day per GL maintenance config.
 *
 * <p>Stores the five-term daily aggregate that must sum to zero after reconciliation.
 * Shared across all settlement product types — the GL maintenance ID and module type
 * together identify the product (e.g. MoneyGram id=6, Western Union id=7).
 *
 * <h3>Sign convention</h3>
 * <ul>
 *   <li>{@code receiveSett} — positive (credit)</li>
 *   <li>{@code exciseDuty}  — positive (credit)</li>
 *   <li>{@code commission}  — positive (credit)</li>
 *   <li>{@code mktShare}    — positive (credit, product-specific; null if not applicable)</li>
 *   <li>{@code sendSett}    — negative (debit)</li>
 *   <li>{@code locTotal}    — as-is from the summary file (typically negative)</li>
 * </ul>
 */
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
public class ImtDailySummary {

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
