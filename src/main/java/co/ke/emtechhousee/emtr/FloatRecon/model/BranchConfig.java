package co.ke.emtechhousee.emtr.FloatRecon.model;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Stores branch-level float configuration.
 * Each branch has a name, a float code, a super-agency code, plus optional
 * EXT lists for both the float side and the super-agency side
 * (some branches have 1-N additional extension codes on each side).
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

    /** Primary M-Pesa store code for the float/retail side. */
    @Column(name = "float_code", nullable = false)
    private String floatCode;

    /** Primary M-Pesa store code for the super-agency side. */
    @Column(name = "super_agency_code", nullable = false)
    private String superAgencyCode;

    /** Primary M-Pesa store name for the float/retail side. */
    @Column(name = "float_mpesa_name", length = 200)
    private String floatMpesaName;

    /** Primary M-Pesa store name for the super-agency side. */
    @Column(name = "super_agency_mpesa_name", length = 200)
    private String superAgencyMpesaName;

    /**
     * Optional additional (EXT) store codes/names for the FLOAT side.
     * Stored in a child table float_branch_float_ext.
     * During reconciliation the balance of the main float store PLUS
     * all float-EXT stores is summed and compared against the core float balance.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "float_branch_float_ext",
            joinColumns = @JoinColumn(name = "branch_config_id",
                    foreignKey = @ForeignKey(name = "fk_float_ext_branch_config"))
    )
    @Builder.Default
    private List<BranchExtEntry> floatExtEntries = new ArrayList<>();

    /**
     * Optional additional (EXT) store codes/names for the SUPER-AGENCY side.
     * Stored in a child table float_branch_superagency_ext.
     * During reconciliation the balance of the main super-agency store PLUS
     * all super-agency-EXT stores is summed and compared against the core
     * super-agency balance.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "float_branch_superagency_ext",
            joinColumns = @JoinColumn(name = "branch_config_id",
                    foreignKey = @ForeignKey(name = "fk_superagency_ext_branch_config"))
    )
    @Builder.Default
    private List<BranchExtEntry> superAgencyExtEntries = new ArrayList<>();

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
