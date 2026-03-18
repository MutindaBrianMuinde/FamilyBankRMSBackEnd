package co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.models;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "rates_configs", uniqueConstraints = {@UniqueConstraint( name = "uk_rate_module_subsidiary",columnNames = {"rate_type", "module_type_id", "subsidiary_id"})})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = {"moduleType", "subsidiary"})
@EqualsAndHashCode(exclude = {"moduleType", "subsidiary"})
public class RatesConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "percentage", nullable = false, precision = 10, scale = 4)
    private BigDecimal percentage;

    @Enumerated(EnumType.STRING)
    @Column(name = "rate_type", nullable = false)
    private RateType rateType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_rates_module_type"))
    private ModuleType moduleType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subsidiary_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_rates_subsidiary"))
    private Subsidiary subsidiary;

    /* STATUS */

    @Column(name = "status", nullable = false)
    private Boolean status = true;

    /* AUDIT FIELDS */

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

    /* ENUM */

    public enum RateType {
        COMMISSION,
        EXCESS_DUTY,
        EXCHANGE,
        WITHHOLDING,
        HEAD_OFFICE,
        MARKET_SHARE
    }
}