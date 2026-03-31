package co.ke.emtechhousee.emtr.FloatRecon.model;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Date;

/**
 * Stores one row per store (STORE_SHORT_CODE) from the M-Pesa CSV — specifically
 * the last Float Account transaction for each store, as extracted by
 * FloatThirdPartyFileReader during float reconciliation.
 */
@Entity
@Table(name = "float_tp_record",
        indexes = {
                @Index(name = "idx_float_tp_module_date", columnList = "module_type_id, recon_date"),
                @Index(name = "idx_float_tp_store", columnList = "store_short_code")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FloatTpRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_float_tp_record_module_type"))
    private ModuleType moduleType;

    @Temporal(TemporalType.DATE)
    @Column(name = "recon_date", nullable = false)
    private Date reconDate;

    @Column(name = "store_short_code", nullable = false, length = 50)
    private String storeShortCode;

    @Column(name = "account_type_name", length = 100)
    private String accountTypeName;

    @Column(name = "receipt_number", length = 100)
    private String receiptNumber;

    @Column(name = "start_timestamp", length = 50)
    private String startTimestamp;

    @Column(name = "end_timestamp", length = 50)
    private String endTimestamp;

    @Column(name = "transaction_party_details", length = 512)
    private String transactionPartyDetails;

    @Column(name = "credit_amount", precision = 20, scale = 4)
    private BigDecimal creditAmount;

    @Column(name = "debit_amount", precision = 20, scale = 4)
    private BigDecimal debitAmount;

    /** Closing balance after the last transaction — used as M-Pesa float balance */
    @Column(name = "balance", precision = 20, scale = 4)
    private BigDecimal balance;

    /** Recon status for this TP record (MATCHED / EXCEPTION) */
    @Column(name = "recon_status", length = 20)
    private String reconStatus;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by")
    private String createdBy;
}

