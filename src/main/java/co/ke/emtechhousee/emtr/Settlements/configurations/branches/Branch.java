package co.ke.emtechhousee.emtr.Settlements.configurations.branches;

import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@Table(name = "branches")
public class Branch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "branch_code", nullable = false, length = 50)
    private String branchCode;

    @Column(name = "legacy_code", length = 50)
    private String legacyCode;

    @Column(name = "terminal_id", length = 50, columnDefinition = "TEXT DEFAULT NULL")
    private String terminalId;

    @Column(name = "settlement_account", nullable = false, length = 100)
    private String settlementAccount;

    @Column(name = "commission_account", length = 100)
    private String commissionAccount;

    @Column(name = "fxgain_account", length = 100)
    private String fxgainAccount;

    @Column(name = "shared_account", length = 100)
    private String sharedAccount;

    @Column(name = "currency", nullable = false, length = 20)
    private String currency;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subsidiary_id", nullable = false)
    private Subsidiary subsidiary;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "branch_module_types",
            joinColumns = @JoinColumn(name = "branch_id"),
            inverseJoinColumns = @JoinColumn(name = "module_type_id")
    )
    private Set<ModuleType> moduleTypes = new LinkedHashSet<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "branch_type", nullable = false, length = 30)
    private BranchType type;

    @Column(name = "is_special_rate", nullable = false, length = 1)
    private String isSpecialRate; //Y or N

    @Column(name = "special_rate_code", length = 50)
    private String specialRateCode;

    @Column(name = "is_head_office", nullable = false, columnDefinition = "BOOLEAN DEFAULT FALSE")
    private Boolean isHeadOffice = false;

    @Column(name = "created_by", nullable = false, length = 255)
    private String createdBy;

    @Column(name = "created_date", nullable = false, updatable = false)
    private LocalDateTime createdDate;

    @Column(name = "updated_by", length = 255)
    private String updatedBy;

    @Column(name = "updated_date")
    private LocalDateTime updatedDate;

    @Column(name = "verified_by", length = 255)
    private String verifiedBy;

    @Column(name = "verified_date")
    private LocalDateTime verifiedDate;

    @Transient
    public ModuleType getModuleType() {
        return moduleTypes.stream().findFirst().orElse(null);
    }

    public void setModuleType(ModuleType moduleType) {
        this.moduleTypes = new LinkedHashSet<>();
        if (moduleType != null) {
            this.moduleTypes.add(moduleType);
        }
    }
}
