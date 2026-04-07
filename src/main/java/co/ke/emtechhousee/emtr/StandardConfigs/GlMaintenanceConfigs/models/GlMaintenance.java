package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models;


import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.math.BigDecimal;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "gl_maintenance",uniqueConstraints = {@UniqueConstraint(name = "uk_gl_maintenance",  columnNames = {"gl_number", "gl_name", "module_type_id"})})
@Getter
@Setter
@ToString(exclude = {"moduleType", "currency"})
@EqualsAndHashCode(exclude = {"moduleType", "currency"})
@NoArgsConstructor
@AllArgsConstructor
public class GlMaintenance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "gl_name", nullable = false)
    private String glName;

    @Column(name = "gl_number", nullable = false, length = 100)
    private String glNumber;

    @Column(name = "statement_account_number", length = 100)
    private String statementAccountNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false, foreignKey = @ForeignKey(name = "fk_gl_maintenance_module_type"))
    private ModuleType moduleType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency_id", nullable = false, foreignKey = @ForeignKey(name = "fk_gl_maintenance_currency"))
    private Currency currency;

    @Column(name = "tolerance")
    private BigDecimal tolerance;

    @Column(name = "access_fee")
    private Integer accessFee = 0;

    @Column(name = "status", nullable = false)
    private Boolean status = false;

    @Column(name = "allow_file_miss", nullable = false, columnDefinition = "boolean default false")
    private Boolean allowFileMiss = false;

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

     public enum ApprovalStatus {
        PENDING,
        APPROVED,
        REJECTED
    }


}