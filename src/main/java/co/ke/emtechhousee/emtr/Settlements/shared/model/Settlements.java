package co.ke.emtechhousee.emtr.Settlements.shared.model;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;


@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Builder
@ToString
@Entity
@Table(name = "settlements")
public class Settlements {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String transactionType;
    private String gl_account;
    private String accountNumber;
    private String cardNumber;
    private Date settlementDate;
    private String settlementTimeStamp;
    private Date valueDate;
    private String referenceNumber;
    private BigDecimal settlementAmount;
    private String subsidiary;
    private String currency;
    private String partTranType;
    private String transParticular;
    private String terminalNumber;
    private String senderAccount;
    private String receiverAccount;
    private String originatorPic;
    private String receiverPic;
    private String customerName;
    private String nationalId;
    private String contractId;
    private String authCode;
    private String performance;
    // Visa-specific fields
    private String fileName;
    private String reportingFor;
    private String rollupTo;
    private String fundsXferEntity;
    private String procDate;
    private String reportDate;
    private Long transactionCount;
    private String batchNumber;
    private String processingCode;
    private String entryMode;
    private String reasonCode;
    private String cnStpCode;
    private String responseCode;
    private BigDecimal commission;
    private BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", foreignKey = @ForeignKey(name = "fk_gl_maintenance"), nullable = false)
    private GlMaintenance glMaintenance;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", foreignKey = @ForeignKey(name = "fk_module_type"), nullable = false)
    private ModuleType moduleType;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_session_id", foreignKey = @ForeignKey(name = "fk_module_session"))
    private ModuleSession session;

    @Column(columnDefinition = "varchar(255)", name = "tran_id")
    private String tranId;
    @Column(columnDefinition = "varchar(255)", name = "legacy_id")
    private String legacyId;
    @Column(columnDefinition = "varchar(100)", name = "branch_code")
    private String branchCode;
    @Column(columnDefinition = "varchar(255)", name = "branch_name")
    private String branchName;
    @Column(columnDefinition = "numeric(19,2)", name = "base_amount")
    private BigDecimal baseAmount;
    @Column(columnDefinition = "numeric(19,2)", name = "fee_amount")
    private BigDecimal feeAmount;
    @Column(columnDefinition = "numeric(19,2)", name = "comm_amount")
    private BigDecimal commAmount;
    @Column(columnDefinition = "numeric(19,2)", name = "total_amount")
    private BigDecimal totalAmount;

}
