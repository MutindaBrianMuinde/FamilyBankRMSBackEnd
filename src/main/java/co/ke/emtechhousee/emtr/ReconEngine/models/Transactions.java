package co.ke.emtechhousee.emtr.ReconEngine.models;

import co.ke.emtechhousee.emtr.ReconEngine.enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import jakarta.persistence.*;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.annotation.CreatedBy;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Date;

@Entity
@RequiredArgsConstructor
@Table(name = "transactions")
@Data
public class Transactions {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String rrn;
    private BigDecimal tranAmount;
    private BigDecimal debitAmount;
    private BigDecimal creditAmount;
    private BigDecimal feeAmount;
    private String tranType;
    private String tranId;
    private Date tranDate;
    private Date valueDate;
    private Date reconDate;
    private Date matchDate;
    private String tranRemarks;
    private String exceptionReason;
    private String tranParticular;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", foreignKey = @ForeignKey(name = "fk_gl_maintenance"), nullable = false)
    private GlMaintenance glMaintenance;
    private SourceType source;
    private String statementAccount;
    private String glAccount;
    private String customerAccount;
    private String phoneNumber;
    private String cardNumber;
    private String status;
    private Boolean isVerified;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String description;

    private String solId;
    private String account;
    private String branch;

    private String processedDate;

    private String refNum;
    private String getTranParticular2;

    private BigDecimal amount;
    private BigDecimal totalAmount;
    private BigDecimal exchangeRate;

    private String refCurrency;
    private String accountCurrency;
    private String transactionCurrency;

    private BigDecimal rate;
    private String channel;
    private String invoiceId;
    private String consumerId;
    private String tranEventCode;
    private String paymentTrackingId;

    private String tranStatus;
    private String finResponseCode;

    private BigDecimal columnA;
    private BigDecimal columnB;
    private BigDecimal columnC;
    private BigDecimal columnD;
    private BigDecimal columnE;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnF;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnG;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnH;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnI;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnJ;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnK;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnL;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnM;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnN;

    @Temporal(TemporalType.DATE)
    private Date columnO;
    @Temporal(TemporalType.DATE)
    private Date columnP;
    private LocalDateTime columnQ;
    private LocalDateTime columnR;
    private Boolean columnS;
    private Boolean columnT;
    private Long columnU;
    private Integer columnV;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnW;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnX;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnY;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnZ;
    @CreationTimestamp
    private LocalDateTime createdAt;
    @UpdateTimestamp
    private LocalDateTime updatedAt;
    @CreatedBy
    private String createdBy;
    private String updatedBy;

    @PrePersist
    @PreUpdate
    private void prePersistUpdate() {
        if ("Exception".equalsIgnoreCase(this.status)) {
            if (this.isVerified == null) {
                this.isVerified = false;
            }
        } else {
            this.isVerified = null;
        }
    }

    public void verifyException(String verifiedBy) {
        if (!"Exception".equalsIgnoreCase(this.status)) {
            throw new IllegalStateException(String.format("Transaction %s is not an Exception (status: %s). " + "Only Exceptions can be verified. ", this.tranId, this.status));
        }
        this.isVerified = true;
        this.updatedBy = verifiedBy;
        this.updatedAt = LocalDateTime.now();
    }

    public void unverifyException(String unverifiedBy) {
        if (!"Exception".equalsIgnoreCase(this.status)) {
            throw new IllegalStateException(String.format("Transaction %s is not an Exception (status: %s). " + "Only Exceptions can be unverified. ", this.tranId, this.status));
        }

        this.isVerified = false;
        this.updatedBy = unverifiedBy;
        this.updatedAt = LocalDateTime.now();
    }

}
