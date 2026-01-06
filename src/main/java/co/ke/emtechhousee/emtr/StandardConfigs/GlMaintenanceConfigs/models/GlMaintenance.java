package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models;

import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.*;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.math.BigDecimal;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "gl_maintenance")
@Data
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
    @JoinColumn(name = "subsidiary_id", nullable = false, foreignKey = @ForeignKey(name = "fk_gl_maintenance_subsidiary"))
    private Subsidiary subsidiary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency_id", nullable = false, foreignKey = @ForeignKey(name = "fk_gl_maintenance_currency"))
    private Currency currency;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false, foreignKey = @ForeignKey(name = "fk_gl_maintenance_module_type"))
    private ModuleType moduleType;

    @Enumerated(EnumType.STRING)
    @Column(name = "recon_type", nullable = false, length = 50)
    private ReconType reconType;

    @Enumerated(EnumType.STRING)
    @Column(name = "process_type", nullable = false, length = 50)
    private ProcessType processType;

    @Column(name = "variance_check", nullable = false)
    private Boolean varianceCheck = true;

    @Column(name = "has_source_balance", nullable = false)
    private Boolean hasSourceBalance = true;

    @Column(name = "has_dest_balance", nullable = false)
    private Boolean hasDestBalance = true;

    @Column(name = "auto_posting", nullable = false)
    private Boolean autoPosting = false;

    @Column(name = "posting_file", nullable = false)
    private Boolean postingFile = false;

    @Column(name = "tolerance")
    private BigDecimal tolerance;

    @Column(name = "access_fee")
    private Integer accessFee = 0;

    @Column(name = "status", nullable = false)
    private Boolean status = true;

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

    public enum ProcessType {
        SETTLEMENT,
        RECONCILIATION
    }

    public enum ReconType {
        MOBILE,
        NOSTROS,
        CARDS,
        IMTS,
        ATM,
        CONTROLLED
    }
}