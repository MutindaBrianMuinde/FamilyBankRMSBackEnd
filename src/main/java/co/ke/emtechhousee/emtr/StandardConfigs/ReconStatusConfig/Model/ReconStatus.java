package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@Entity
@Table(name = "recon_statuses")
@AllArgsConstructor
@NoArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class ReconStatus {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "status_name", nullable = false)
    private String statusName;

    @Column(name = "reason", nullable = false)
    private String reason;

    @Column(name = "priority", nullable = false)
    private Integer priority;

    @Column(name = "is_carried_forward")
    private Boolean isCarriedForward = false;

    @Column(name = "has_manual_matching")
    private Boolean hasManualMatching = false;

    @Column(name = "is_used_to_process_other_statuses")
    private Boolean isUsedToProcessOtherStatuses = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ActivationStatus status = ActivationStatus.PENDING_ACTIVATION;

    @Enumerated(EnumType.STRING)
    @Column(name = "prev_status")
    private ActivationStatus prevStatus;

    @Column(name = "is_active")
    private Boolean isActive = false;


    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", referencedColumnName = "id", nullable = false)
    @JsonBackReference
    private ModuleType moduleType;

    @OneToMany(mappedBy = "reconStatus", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequenceOrder ASC")
    @JsonManagedReference
    private List<StatusCondition> conditions = new ArrayList<>();



    //Auditing Fields
    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @CreatedBy
    @Column(name = "created_by", nullable = false, updatable = false)
    private String createdBy;

    @LastModifiedDate
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @LastModifiedBy
    @Column(name = "updated_by")
    private String updatedBy;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "deleted_by")
    private String deletedBy;

    @Column(name = "restored_at")
    private LocalDateTime restoredAt;

    @Column(name = "restored_by")
    private String restoredBy;


    @Column(name = "marked_for_deletion_at")
    private LocalDateTime markedForDeletionAt;

    @Column(name = "marked_for_deletion_by")
    private String markedForDeletionBy;

    @Column(name = "marked_for_restoration_at")
    private LocalDateTime markedForRestorationAt;

    @Column(name = "marked_for_restoration_by")
    private String markedForRestorationBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "reviewed_by")
    private String reviewedBy;

    @Column(name = "review_reason")
    private String reviewReason;

    @Column(name = "requested_by")
    private String requestedBy;


    @Transient
    public String getModuleName() {
        return moduleType != null ? moduleType.getModuleName() : null;
    }

    @Transient
    public Long getModuleTypeId() {
        return moduleType != null ? moduleType.getId() : null;
    }


    public void addCondition(StatusCondition condition) {
        conditions.add(condition);
        condition.setReconStatus(this);
    }

    public void removeCondition(StatusCondition condition) {
        conditions.remove(condition);
        condition.setReconStatus(null);
    }


    public void markPendingDeactivation(String username) {
        this.isActive = false;
        this.prevStatus = this.status;
        this.status = ActivationStatus.PENDING_DEACTIVATION;

        this.markedForDeletionAt = LocalDateTime.now();
        this.markedForDeletionBy = username;
        this.requestedBy = username;
    }

    public void markDeactivated(String username) {
        this.isActive = false;
        this.status = ActivationStatus.INACTIVE;

        this.deletedAt = LocalDateTime.now();
        this.deletedBy = username;
    }

    public void markPendingRestoration(String username) {
        this.isActive = false;
        this.status = ActivationStatus.PENDING_RESTORATION;

        this.markedForRestorationAt = LocalDateTime.now();
        this.markedForRestorationBy = username;
        this.requestedBy = username;
    }

    public void markRestored(String username) {
        this.isActive = true;
        this.status = ActivationStatus.ACTIVE;

        this.restoredAt = LocalDateTime.now();
        this.restoredBy = username;
    }

    public void markActivated(String username) {
        this.isActive = true;
        this.status = ActivationStatus.ACTIVE;

        this.reviewedAt = LocalDateTime.now();
        this.reviewedBy = username;
    }

    public void markRejected(String username) {
        this.isActive = false;
        this.status = ActivationStatus.REJECTED;

        this.reviewedAt = LocalDateTime.now();
        this.reviewedBy = username;
    }

    public void markPendingDeletion(String username) {
        this.isActive = false;
        this.prevStatus = this.status;
        this.status = ActivationStatus.PENDING_DELETION;

        this.markedForDeletionAt = LocalDateTime.now();
        this.markedForDeletionBy = username;
        this.requestedBy = username;
    }



    public enum OperationType {
        DATE_COMPARISON,
        TEXT_PREFIX,
        TEXT_SUFFIX,
        TEXT_CONTAINS,
        TEXT_EQUALS,
        TEXT_NOT_EQUALS,
        REGEX_PATTERN_MATCH,
        AMOUNT_DIFF,
        NUMERIC_COMPARISON
    }

    public enum ConditionCategory {
        SOURCE,
        DESTINATION,
        SOURCE_VS_SOURCE,
        DESTINATION_VS_DESTINATION,
        SOURCE_VS_DESTINATION
    }

}
