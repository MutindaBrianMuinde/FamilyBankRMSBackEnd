package co.ke.emtechhousee.emtr.Utils.Httum.Model;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "httum_config")
public class HttumConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false, foreignKey = @ForeignKey(name = "fk_httum_config_module_type"))
    private ModuleType moduleType;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false)
    private SourceAccountType sourceType;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_category", nullable = false)
    private TransactionCategory transactionCategory = TransactionCategory.MAIN;

    // Customer Account Column Configuration
    @Column(name = "customer_account_column", nullable = false)
    private String customerAccountColumn = "customerAccount"; // Default column name

    @Column(name = "status", nullable = false)
    private Boolean status = true;
    private Boolean deleted = false;


    // GL Entry Configurations (One-to-Many relationship)
    @OneToMany(mappedBy = "httumConfig", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<GlEntryConfig> glEntryConfigs = new ArrayList<>();

    // Maker-Checker fields
    @Column(name = "approval_status", nullable = false)
    @Enumerated(EnumType.STRING)
    private ApprovalStatus approvalStatus = ApprovalStatus.PENDING;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @Column(name = "approved_by")
    private String approvedBy;

    @Column(name = "rejected_by")
    private String rejectedBy;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;
    @Column(name = "source_code")
    private String sourceCode;

    @Column(name = "upload_stat")
    private String uploadStat;

    @Column(name = "ccy_cd")
    private String ccyCd;

    @Column(name = "txn_code")
    private String txnCode;

    public enum AccountType {
        CORE,      // GL Account (solId)
        CUSTOMER   // Customer Account
    }

    public enum SourceAccountType {
        CORE,        // Core system
        DESTINATION  // Destination/Third party
    }

    public enum ApprovalStatus {
        PENDING,
        APPROVED,
        REJECTED,
        PENDING_DELETE
    }
    public enum TransactionCategory {
        MAIN,      // Main transaction
        CHARGE     // Charge transaction
    }

    public void approve(String approver) {
        if (this.createdBy.equals(approver)) {
            throw new IllegalStateException("Maker cannot approve their own entry");
        }
        this.approvalStatus = ApprovalStatus.APPROVED;
        this.approvedBy = approver;
        this.approvedAt = LocalDateTime.now();
        this.status = true;
    }

    public void reject(String rejector, String reason) {
        if (this.createdBy.equals(rejector)) {
            throw new IllegalStateException("Maker cannot reject their own entry");
        }
        this.approvalStatus = ApprovalStatus.REJECTED;
        this.rejectedBy = rejector;
        this.rejectionReason = reason;
        this.rejectedAt = LocalDateTime.now();
        this.status = false;
    }


    public void requestDelete(String user) {
        this.approvalStatus = ApprovalStatus.PENDING_DELETE;
        this.status = false;
        this.updatedBy = user;
    }

    public void approveDelete(String user) {
        this.deleted = true;
        this.status = false;
        this.approvalStatus = ApprovalStatus.APPROVED;
        this.approvedBy = user;
        this.approvedAt = LocalDateTime.now();
    }

    // Helper methods for GL Entry Configs
    public void addGlEntryConfig(GlEntryConfig glEntryConfig) {
        glEntryConfigs.add(glEntryConfig);
        glEntryConfig.setHttumConfig(this);
    }

    public void removeGlEntryConfig(GlEntryConfig glEntryConfig) {
        glEntryConfigs.remove(glEntryConfig);
        glEntryConfig.setHttumConfig(null);
    }

    public void clearGlEntryConfigs() {
        glEntryConfigs.forEach(config -> config.setHttumConfig(null));
        glEntryConfigs.clear();
    }
}


