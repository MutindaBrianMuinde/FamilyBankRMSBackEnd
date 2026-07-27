package co.ke.emtechhousee.emtr.ReconEngine.models;

import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchAction;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.annotation.CreatedBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;

@Entity
@Table(name = "transactions", indexes = {
        @Index(name = "idx_outstanding_lookup",
                columnList = "moduleTypeId,source,status,reconDate,matchDate"),
        @Index(name = "idx_module_source_status",
                columnList = "moduleTypeId,source,status"),
        @Index(name = "idx_recon_match_dates",
                columnList = "reconDate,matchDate")
})
@Getter
@Setter
@ToString(exclude = {"glMaintenance", "moduleType"})
@EqualsAndHashCode(exclude = {"glMaintenance", "moduleType"})
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Transactions {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "transactions_seq")
    @SequenceGenerator(name = "transactions_seq", sequenceName = "transactions_seq", allocationSize = 50)
    private Long id;
    @Column(length = 500)
    private String rrn;
    private String solId;
    private String customerAccount;
    private String accountNumber;
    @Column(length = 500)
    private String tranId;
    private String branch;
    @Temporal(TemporalType.DATE)
    private Date tranDate;
    @Temporal(TemporalType.DATE)
    private Date valueDate;
    private BigDecimal commissionAmount;
    private BigDecimal fxAmount;
    private String agentCode;
    @Column(length = 500)
    private String refNum;
    @Column(length = 1000)
    private String tranRemarks;
    @Column(length = 1000)
    private String tranParticular;
    @Column(length = 1000)
    private String tranParticular2;
    private String tranType;
    private BigDecimal tranAmount;
    private BigDecimal totalAmount;
    private BigDecimal originalAmount;
    private BigDecimal feeAmount;
    private String refCurrency;
    private String accountCurrency;
    private String transactionCurrency;
    private BigDecimal rate;
    private String channel;
    private String invoiceId;
    private String consumerId;
    private String tranEventCode;
    @Column(length = 500)
    private String paymentTrackingId;
    private String tranStatus;
    private String statementAccount;
    private String glAccount;
    private String phoneNumber;
    private String cardNumber;
    private String serialNumber;
    private BigDecimal runningBalance;
    @Transient
    private Integer sequenceNumber;
    @Transient
    @Builder.Default
    private boolean isCarriedForward = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = true,
            foreignKey = @ForeignKey(name = "fk_transaction_session"))
    private ModuleSession session;
    private Long matchedOnSessionId;
    @Temporal(TemporalType.DATE)
    private Date reconDate;
    @Temporal(TemporalType.DATE)
    private Date matchDate;
    @Temporal(TemporalType.DATE)
    private Date lastCheckedDate;
    private Long lastCheckedSessionId;
    @CreationTimestamp
    private Date processedDate;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", foreignKey = @ForeignKey(name = "fk_gl_maintenance"), nullable = false)
    private GlMaintenance glMaintenance;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", foreignKey = @ForeignKey(name = "fk_module_type"), nullable = false)
    private ModuleType moduleType;
    /// /Normalized for faster queries to get outstanding txns per module
    @Column(name = "module_type_id", insertable = false, updatable = false)
    private Long moduleTypeId;
    @Enumerated(EnumType.STRING)
    private SourceType source;
    private String status;
    private Boolean isVerified;

    private BigDecimal openingBalance;
    private BigDecimal closingBalance;
    private String senderAccount;
    private String receiverAccount;

    @Column(columnDefinition = "TEXT")
    private String description;
    @Column(length = 1000)
    private String exceptionReason;
    private BigDecimal columnA;
    private BigDecimal columnB;
    private BigDecimal columnC;
    private BigDecimal columnD;
    private BigDecimal columnE;

    @Column(columnDefinition = "TEXT")
    private String columnF;

    @Column(columnDefinition = "TEXT")
    private String columnG;

    @Column(columnDefinition = "TEXT")
    private String columnH;

    @Column(columnDefinition = "TEXT")
    private String columnI;

    @Column(columnDefinition = "TEXT")
    private String columnJ;

    @Column(columnDefinition = "TEXT")
    private String columnK;

    @Column(columnDefinition = "TEXT")
    private String columnL;

    @Column(columnDefinition = "TEXT")
    private String columnM;

    @Column(columnDefinition = "TEXT")
    private String columnN;

    @Temporal(TemporalType.TIMESTAMP)
    private LocalDateTime columnO;
    @Temporal(TemporalType.TIMESTAMP)
    private LocalDateTime columnP;
    @Temporal(TemporalType.TIMESTAMP)
    private LocalDateTime columnQ;
    @Temporal(TemporalType.TIMESTAMP)
    private LocalDateTime columnR;
    private Boolean columnS;
    private Boolean columnT;
    private Long columnU;
    private Integer columnV;
    @Column(columnDefinition = "TEXT")
    private String columnW;
    @Column(columnDefinition = "TEXT")
    private String columnX;
    @Column(columnDefinition = "TEXT")
    private String columnY;
    @Column(columnDefinition = "TEXT")
    private String columnZ;

    // Bridge extraction — transient, in-memory only, used to match/backfill "Extract from Bridge"
    // column mappings during a single reconciliation run; never persisted.
    @Transient
    private String bridgeJoinKeyValue;
    @Transient
    private java.util.Map<String, String> bridgeValuesByColumn;

    @CreationTimestamp
    private LocalDateTime createdAt;
    @UpdateTimestamp
    private LocalDateTime updatedAt;
    @CreatedBy
    private String createdBy;
    private String updatedBy;
    @Builder.Default
    private  String postedFlag = "N";
    @Builder.Default
    private  String verifiedForPosting ="N";
    @Column(length = 500)
    private  String postedComent;
    private  String VerifiedBy;
    private  String markedBy;

    @Enumerated(EnumType.STRING)
    private ManualMatchStatus manualMatchStatus;
    @Column(length = 1000, columnDefinition = "TEXT")
    private String manualMatchReason;
    @Enumerated(EnumType.STRING)
    private ManualMatchAction manualMatchAction;
    private String manualMatchRequestedBy;
    private String manualMatchReviewedBy;
    private String manualMatchBatchId;
    private Long correspondingManualMatchTransactionId;
    private LocalDateTime manualMatchRequestedAt;
    private LocalDateTime manualMatchReconDate;
    private LocalDateTime manualMatchReviewedAt;
    @Column(length = 500)
    private String uniqueRef;
    @Column(length = 500)
    private String correspondingRef;
    private Boolean bridgeUsedFlag;
    private LocalDate lastFlagged;
    @Builder.Default
    private Boolean isExcludedInRecon = false;
    private Boolean createdByMovement = false;

//    @ElementCollection(fetch = FetchType.LAZY)
//    @CollectionTable(
//            name = "transaction_outstanding_tracker",
//            joinColumns = @JoinColumn(
//                    name = "transaction_id",
//                    foreignKey = @ForeignKey(
//                            name = "fk_tracker_transaction",
//                            foreignKeyDefinition = "FOREIGN KEY (transaction_id) REFERENCES transactions(id) ON DELETE CASCADE"
//                    )
//            ),
//            uniqueConstraints = @UniqueConstraint(
//                    name = "uk_txn_date",
//                    columnNames = {"transaction_id", "recon_date", "session_id", "status"}
//            ),
//            indexes = {
//                    @Index(
//                            name = "idx_tracker_date_status_txn",
//                            columnList = "recon_date, status, transaction_id"
//                    )
//            }
//    )
//    @OrderBy("reconDate DESC")
//    private List<OutstandingTracker> outstandingTracker;

    @OneToMany(mappedBy = "transaction", fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("firstSeenDate DESC")
    private List<NewOutstandingTracker> outstandingTrackers;

    @PrePersist
    @PreUpdate
    private void prePersistUpdate() {
        if (CONSTANTS.EXCEPTION.equalsIgnoreCase(this.status)) {
            if (this.isVerified == null) {
                this.isVerified = false;
            }
        } else {
            this.isVerified = null;
        }
    }

    public void verifyException(String verifiedBy) {
        if (!CONSTANTS.EXCEPTION.equalsIgnoreCase(this.status)) {
            throw new IllegalStateException(String.format("Transaction %s is not an Exception (status: %s). " + "Only Exceptions can be verified. ", this.tranId, this.status));
        }
        this.isVerified = true;
        this.updatedBy = verifiedBy;
        this.updatedAt = LocalDateTime.now();
    }

    public void unverifyException(String unverifiedBy) {
        if (!CONSTANTS.EXCEPTION.equalsIgnoreCase(this.status)) {
            throw new IllegalStateException(String.format("Transaction %s is not an Exception (status: %s). " + "Only Exceptions can be unverified. ", this.tranId, this.status));
        }

        this.isVerified = false;
        this.updatedBy = unverifiedBy;
        this.updatedAt = LocalDateTime.now();
    }

    @Transient
    public long getAgeInDays() {
        if (!CONSTANTS.EXCEPTION.equalsIgnoreCase(this.status) || tranDate == null) {
            return 0L;
        }

        LocalDate tranLocalDate = Instant.ofEpochMilli(reconDate.getTime())
                .atZone(ZoneOffset.UTC)
                .toLocalDate();

        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        long days = ChronoUnit.DAYS.between(tranLocalDate, today);

        return days >= 0 ? days : 0;
    }


}
