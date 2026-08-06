package co.ke.emtechhousee.emtr.Utils.GLBalances.Model;


import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.Branch;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.*;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Date;

@ToString
@Data
@Entity
@AllArgsConstructor
@NoArgsConstructor
@DynamicUpdate
@Builder
@EqualsAndHashCode(of = {"id"})
@Table(
        name = "gl_balance",
        indexes = {
                @Index(name = "idx_gl_balance_lookup", columnList = "glAccount, reconDate, sourceType, session_id"),
                @Index(name = "idx_gl_balance_manual_lookup", columnList = "manuallyInserted, reconDate"),
                @Index(name = "idx_gl_balance_custom_source", columnList = "customSource")
        }
)
//trigger auto update
public class GLBalance implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String glAccount;


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "file_config_id", foreignKey = @ForeignKey(name = "fk_gl_balance_file_config"))
    private FileConfig fileConfig;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", foreignKey = @ForeignKey(name = "fk_gl_balance_gl_maintenance"), nullable = false)
    private GlMaintenance glMaintenance;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", foreignKey = @ForeignKey(name = "fk_gl_balance_module_type"), nullable = false)
    private ModuleType moduleType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency_id", foreignKey = @ForeignKey(name = "fk_gl_balance_currency"))
    private Currency currency;

//    private String branchCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", foreignKey = @ForeignKey(name = "fk_gl_balance_to_branch"))
    private ReconBranches branch;

    private Double openingBalance;
    private Double closingBalance;
    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "VARCHAR(50)")
    private SourceType sourceType;
    private String fileType;
    @Column(name = "balance_tag")
    private String tag;
    private Date reconDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = true,
            foreignKey = @ForeignKey(name = "fk_gl_balance_session"))
    private ModuleSession session;
    private String customSource;
    @Builder.Default
    private Boolean manuallyInserted = false;
    @Builder.Default
    private Boolean status = false;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ApprovalStatus approvalStatus = ApprovalStatus.PENDING;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;

    @Builder.Default
    private Boolean settled=Boolean.FALSE;

    private String createdBy;
    private String updatedBy;
    private String deletedBy;
    private String requestedBy;
    private String reason;
    private String verifiedBy;

    public enum ApprovalStatus {
        PENDING,
        APPROVED,
        REJECTED
    }

}
