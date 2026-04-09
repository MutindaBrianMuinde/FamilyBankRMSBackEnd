package co.ke.emtechhousee.emtr.FloatRecon.model;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Date;

/**
 * Stores the daily float reconciliation result per module.
 *
 * Core file      -> superAgencyBalance + floatBalance
 * 3rd-party file -> mpesaSuperAgencyFloat + mpesaFloat
 *
 * Variances:
 *   floatVariance       = floatBalance       - mpesaFloat
 *   superAgencyVariance = superAgencyBalance - mpesaSuperAgencyFloat
 */
@Entity
@Table(name = "float_recon_record",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_float_recon_module_date",
                columnNames = {"module_type_id", "recon_date"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FloatReconRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_float_recon_module_type"))
    private ModuleType moduleType;

    @Temporal(TemporalType.DATE)
    @Column(name = "recon_date", nullable = false)
    private Date reconDate;

    // Core side
    @Column(name = "super_agency_balance", precision = 20, scale = 2)
    private BigDecimal superAgencyBalance;

    @Column(name = "float_balance", precision = 20, scale = 2)
    private BigDecimal floatBalance;

    // Third-party (M-Pesa) side
    @Column(name = "mpesa_float", precision = 20, scale = 2)
    private BigDecimal mpesaFloat;

    @Column(name = "mpesa_super_agency_float", precision = 20, scale = 2)
    private BigDecimal mpesaSuperAgencyFloat;

    // Variances
    @Column(name = "float_variance", precision = 20, scale = 2)
    private BigDecimal floatVariance;

    @Column(name = "super_agency_variance", precision = 20, scale = 2)
    private BigDecimal superAgencyVariance;

    /**
     * MATCHED  - both variances are zero (within tolerance)
     * VARIANCE - at least one variance is non-zero
     * PARTIAL  - one side of the file was missing/empty
     */
    @Column(name = "recon_status", length = 20)
    private String reconStatus;

    @Column(name = "remarks", length = 512)
    private String remarks;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by")
    private String createdBy;
}

