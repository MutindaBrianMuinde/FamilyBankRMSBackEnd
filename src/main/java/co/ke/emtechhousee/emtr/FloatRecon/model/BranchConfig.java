package co.ke.emtechhousee.emtr.FloatRecon.model;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/**
 * Stores branch-level float configuration.
 * 
 * NEW STRUCTURE (2024):
 * - Each branch has a branchCode (0, 1, 2, ...) that maps to the core CSV files
 * - Core files come as two separate CSV files:
 *   - A01040003 file: contains branch codes and consolidated float balances
 *   - A01040007 file: contains branch codes and consolidated super-agency balances
 * - M-Pesa stores (floatCode + floatExtEntries, superAgencyCode + superAgencyExtEntries) 
 *   are summed during reconciliation
 * - Core balances are already consolidated per branch (no EXT in core files)
 * 
 * Reconciliation:
 * - Core Float balance (from A01040003 file) vs Sum of ALL M-Pesa float stores
 * - Core Super Agency balance (from A01040007 file) vs Sum of ALL M-Pesa SA stores
 */
@Entity
@Table(name = "float_branch_config",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_branch_code_module",
                columnNames = {"branch_code", "module_type_id"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BranchConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Branch code from core files (0=HO, 1=Kiambu, 2=Githunguri, etc.)
     * This is the key used to match balances from the new core CSV file structure.
     */
    @Column(name = "branch_code", nullable = false)
    private Integer branchCode;

    @Column(name = "branch_name", nullable = false)
    private String branchName;

    /** Primary M-Pesa store code for the float/retail side. */
    @Column(name = "float_code")
    private String floatCode;

    /** Primary M-Pesa store code for the super-agency side. */
    @Column(name = "super_agency_code")
    private String superAgencyCode;

    /** Primary M-Pesa store name for the float/retail side. */
    @Column(name = "float_mpesa_name", length = 200)
    private String floatMpesaName;

    /** Primary M-Pesa store name for the super-agency side. */
    @Column(name = "super_agency_mpesa_name", length = 200)
    private String superAgencyMpesaName;

    /**
     * Additional M-Pesa store codes/names for the FLOAT side.
     * During reconciliation ALL float stores (main floatCode + all EXT entries) are summed
     * and compared against the single consolidated core float balance.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "float_branch_float_ext",
            joinColumns = @JoinColumn(name = "branch_config_id",
                    foreignKey = @ForeignKey(name = "fk_float_ext_branch_config"))
    )
    @Builder.Default
    private Set<BranchExtEntry> floatExtEntries = new HashSet<>();

    /**
     * Additional M-Pesa store codes/names for the SUPER-AGENCY side.
     * During reconciliation ALL super-agency stores (main superAgencyCode + all EXT entries) 
     * are summed and compared against the single consolidated core super-agency balance.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "float_branch_superagency_ext",
            joinColumns = @JoinColumn(name = "branch_config_id",
                    foreignKey = @ForeignKey(name = "fk_superagency_ext_branch_config"))
    )
    @Builder.Default
    private Set<BranchExtEntry> superAgencyExtEntries = new HashSet<>();

    @Column(name = "status", nullable = false)
    @Builder.Default
    private Boolean status = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_branch_config_module_type"))
    private ModuleType moduleType;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;
}
