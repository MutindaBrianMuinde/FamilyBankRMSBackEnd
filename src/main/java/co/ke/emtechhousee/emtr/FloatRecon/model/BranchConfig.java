package co.ke.emtechhousee.emtr.FloatRecon.model;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Stores branch-level float configuration.
 * Each branch has a name, a float code (identifies the float GL/account in the core file),
 * and a superagency code (identifies the superagency GL/account in the core file).
 */
@Entity
@Table(name = "float_branch_config")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BranchConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "branch_name", nullable = false)
    private String branchName;

    /**
     * The code/account number used in the core file to identify the float balance row
     * for this branch.
     */
    @Column(name = "float_code", nullable = false)
    private String floatCode;

    /**
     * The code/account number used in the core file to identify the superagency balance row
     * for this branch.
     */
    @Column(name = "super_agency_code", nullable = false)
    private String superAgencyCode;

    /**
     * The M-Pesa store/account name for the float side of this branch
     * (matches the store name in the M-Pesa statement).
     */
    @Column(name = "float_mpesa_name", length = 200)
    private String floatMpesaName;

    /**
     * The M-Pesa store/account name for the super-agency side of this branch.
     */
    @Column(name = "super_agency_mpesa_name", length = 200)
    private String superAgencyMpesaName;

    /**
     * The M-Pesa store code for the EXT (extension) account of this branch,
     * used by branches that have three M-Pesa codes (e.g. Kiambu: retail, EXT, super-agency).
     */
    @Column(name = "ext_code", length = 50)
    private String extCode;

    /**
     * The M-Pesa store name for the EXT (extension) account of this branch.
     */
    @Column(name = "ext_mpesa_name", length = 200)
    private String extMpesaName;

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
}

