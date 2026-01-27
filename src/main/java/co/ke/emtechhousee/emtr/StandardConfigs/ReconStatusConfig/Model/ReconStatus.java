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

    @Column(name = "is_active")
    private Boolean isActive = true;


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


    public void markDeleted(String username) {
        this.isActive = false;

        this.deletedAt = LocalDateTime.now();
        this.deletedBy = username;

        this.restoredAt = null;
        this.restoredBy = null;
    }

    public void markRestored(String username) {
        this.isActive = true;

        this.deletedAt = null;
        this.deletedBy = null;

        this.restoredAt = LocalDateTime.now();
        this.restoredBy = username;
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
