package co.ke.emtechhousee.emtr.settlements.configurations.GlConfigs.models;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "settlement_gl_configs", uniqueConstraints = {@UniqueConstraint(name = "uk_settlement_gl_config", columnNames = {"config_type","module_type_id","currency_id", "subsidiary_id"})})
@Getter
@Setter
@ToString(exclude = {"moduleType", "currency", "subsidiary"})
@EqualsAndHashCode(exclude = {"moduleType", "currency", "subsidiary"})
@NoArgsConstructor
@AllArgsConstructor
public class SettlementGlConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "gl_account", nullable = false)
    private String glAccount;

    @Enumerated(EnumType.STRING)
    @Column(name = "config_type", nullable = false)
    private ConfigType configType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_settlement_gl_module_type"))
    private ModuleType moduleType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_settlement_gl_currency"))
    private Currency currency;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subsidiary_id",
            foreignKey = @ForeignKey(name = "fk_settlement_gl_subsidiary"))
    private Subsidiary subsidiary;

    /* COMMON SYSTEM FIELDS */

    @Column(name = "status", nullable = false)
    private Boolean status = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false)
    private ApprovalStatus approvalStatus = ApprovalStatus.PENDING;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @Column(name = "deleted_by")
    private String deletedBy;

    private String requestedBy;

    private String reason;

    private String verifiedBy;

    /* ENUMS */

    public enum ApprovalStatus {
        PENDING,
        APPROVED,
        REJECTED
    }

    public enum ConfigType {
        COMMISSION,
        EXCESS_DUTY,
        SETTLEMENT,
        WITHHOLDING_TAX,
        MARKETING
    }
}
