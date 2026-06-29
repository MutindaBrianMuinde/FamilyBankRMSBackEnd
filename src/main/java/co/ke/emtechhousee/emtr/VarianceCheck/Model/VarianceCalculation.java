package co.ke.emtechhousee.emtr.VarianceCheck.Model;

import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "variance_calculations", indexes = {
        @Index(name = "idx_recon_date_gl_id", columnList = "recon_date, gl_maintenance_id")
})
@AllArgsConstructor
@NoArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class VarianceCalculation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recon_date", nullable = false)
    private LocalDate reconDate;

    @Column(name = "prev_source_closing_bal")
    private BigDecimal prevSourceClosingBal;

    @Column(name = "prev_destination_closing_bal")
    private BigDecimal prevDestinationClosingBal;

    @Column(name = "current_source_closing_bal")
    private BigDecimal currentSourceClosingBal;

    @Column(name = "current_destination_closing_bal")
    private BigDecimal currentDestinationClosingBal;

    @Column(name = "current_source_debits")
    private BigDecimal currentSourceDebits;

    @Column(name = "current_source_credits")
    private BigDecimal currentSourceCredits;

    @Column(name = "current_destination_debits")
    private BigDecimal currentDestinationDebits;

    @Column(name = "current_destination_credits")
    private BigDecimal currentDestinationCredits;

    @Column(name = "source_debits_carried_forward")
    private BigDecimal sourceDebitsCarriedForward;

    @Column(name = "source_credits_carried_forward")
    private BigDecimal sourceCreditsCarriedForward;

    @Column(name = "destination_debits_carried_forward")
    private BigDecimal destinationDebitsCarriedForward;

    @Column(name = "destination_credits_carried_forward")
    private BigDecimal destinationCreditsCarriedForward;

    @Column(name = "source_variance")
    private BigDecimal sourceVariance;

    @Column(name = "destination_variance")
    private BigDecimal destinationVariance;

    @Column(name = "net_computed_variance")
    private BigDecimal netComputedVariance;

    //For Nostros only
    private boolean hasMTs;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", referencedColumnName = "id", nullable = false)
    private GlMaintenance glMaintenance;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency_id", referencedColumnName = "id")
    private Currency currency;



    //Auditing Fields
    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @CreatedBy
    @Column(name = "created_by", nullable = false, updatable = false)
    private String createdBy;
}
