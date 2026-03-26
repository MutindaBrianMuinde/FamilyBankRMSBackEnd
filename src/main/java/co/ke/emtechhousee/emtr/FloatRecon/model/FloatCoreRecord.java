package co.ke.emtechhousee.emtr.FloatRecon.model;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Date;

/**
 * Stores one row per branch read from the core treasury trial-balance file.
 * Populated by FloatCoreFileReader during float reconciliation.
 */
@Entity
@Table(name = "float_core_record",
        indexes = {
                @Index(name = "idx_float_core_module_date", columnList = "module_type_id, recon_date"),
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

    @Column(name = "branch_name", nullable = false)
    private String branchName;

    @Column(name = "float_gl_code", length = 50)
    private String floatGlCode;

    @Column(name = "float_balance", precision = 20, scale = 4)
    private BigDecimal floatBalance;

    @Column(name = "super_agency_gl_code", length = 50)
    private String superAgencyGlCode;

    @Column(name = "super_agency_balance", precision = 20, scale = 4)
    private BigDecimal superAgencyBalance;

    /** Float RRN — float_code from float_branch_config for this branch */
    @Column(name = "float_rrn", length = 100)
    private String floatRrn;

    /**
     * Comma-separated list of EXT store codes for the float side.
     * Balances from these stores are summed with floatRrn balance when matching.
     */
    @Column(name = "float_ext_rrns", length = 500)
    private String floatExtRrns;

    /** Super-agency RRN — super_agency_code from float_branch_config for this branch */
    @Column(name = "super_agency_rrn", length = 100)
    private String superAgencyRrn;

    /**
     * Comma-separated list of EXT store codes for the super-agency side.
     * Balances from these stores are summed with superAgencyRrn balance when matching.
     */
    @Column(name = "super_agency_ext_rrns", length = 500)
    private String superAgencyExtRrns;

    /** Recon status for the float side (MATCHED / EXCEPTION) */
    @Column(name = "float_recon_status", length = 20)
    private String floatReconStatus;

    /** Recon status for the super-agency side (MATCHED / EXCEPTION) */
    @Column(name = "superagency_recon_status", length = 20)
    private String superAgencyReconStatus;

    /**
     * Overall recon status for this branch record.
     * MATCHED only when both floatReconStatus and superAgencyReconStatus are MATCHED,
     * otherwise EXCEPTION.
     */
    @Column(name = "recon_status", length = 20)
    private String reconStatus;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by")
    private String createdBy;
}

