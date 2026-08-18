package co.ke.emtechhousee.emtr.FloatRecon.model;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Date;

/**
 * Stores one row per branch read from the core CSV files during float reconciliation.
 * 
 * NEW STRUCTURE (2024):
 * - Core files now come as two separate CSV files:
 *   - Float file (A01040003): contains branch codes and consolidated float balances
 *   - Super Agency file (A01040007): contains branch codes and consolidated SA balances
 * - Branch code is used as the primary key for matching (not branch name)
 * - Balances are already consolidated in core files (no EXT breakdown in core)
 * - M-Pesa stores are summed (main + all EXT) and compared against single core balance
 */
@Entity
@Table(name = "float_core_record",
        indexes = {
                @Index(name = "idx_float_core_module_date", columnList = "module_type_id, recon_date"),
                @Index(name = "idx_float_core_branch_code", columnList = "branch_code"),
                @Index(name = "idx_float_core_branch", columnList = "branch_name")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FloatCoreRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_float_core_record_module_type"))
    private ModuleType moduleType;

    @Temporal(TemporalType.DATE)
    @Column(name = "recon_date", nullable = false)
    private Date reconDate;

    /**
     * Branch code from core files (0=HO, 1=Kiambu, 2=Githunguri, etc.)
     * This is the key used to match with BranchConfig.
     */
    @Column(name = "branch_code", nullable = false)
    private Integer branchCode;

    /** Branch name (resolved from BranchConfig using branchCode) */
    @Column(name = "branch_name", nullable = false)
    private String branchName;

    /** GL code for float balance (A01040003) */
    @Column(name = "float_gl_code", length = 50)
    private String floatGlCode;

    /** Consolidated float balance from core file (LCY_CLOSING_AMOUNT) */
    @Column(name = "float_balance", precision = 20, scale = 4)
    private BigDecimal floatBalance;

    /** GL code for super agency balance (A01040007) */
    @Column(name = "super_agency_gl_code", length = 50)
    private String superAgencyGlCode;

    /** Consolidated super agency balance from core file (LCY_CLOSING_AMOUNT) */
    @Column(name = "super_agency_balance", precision = 20, scale = 4)
    private BigDecimal superAgencyBalance;

    /**
     * Total M-Pesa float balance (sum of main floatCode + all floatExtEntries).
     * Calculated during reconciliation and stored for reporting/audit.
     */
    @Column(name = "mpesa_float_total", precision = 20, scale = 4)
    private BigDecimal mpesaFloatTotal;

    /**
     * Total M-Pesa super agency balance (sum of main superAgencyCode + all superAgencyExtEntries).
     * Calculated during reconciliation and stored for reporting/audit.
     */
    @Column(name = "mpesa_super_agency_total", precision = 20, scale = 4)
    private BigDecimal mpesaSuperAgencyTotal;

    /** Float variance: floatBalance - mpesaFloatTotal */
    @Column(name = "float_variance", precision = 20, scale = 4)
    private BigDecimal floatVariance;

    /** Super Agency variance: superAgencyBalance - mpesaSuperAgencyTotal */
    @Column(name = "super_agency_variance", precision = 20, scale = 4)
    private BigDecimal superAgencyVariance;

    /** Recon status for the float side (MATCHED / EXCEPTION) */
    @Column(name = "float_recon_status", length = 20)
    private String floatReconStatus;

    /** Recon status for the super-agency side (MATCHED / EXCEPTION) */
    @Column(name = "superagency_recon_status", length = 20)
    private String superAgencyReconStatus;

    /**
     * Overall recon status for this branch record.
     * MATCHED only when both configured sides match, otherwise EXCEPTION.
     */
    @Column(name = "recon_status", length = 20)
    private String reconStatus;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by")
    private String createdBy;
}

