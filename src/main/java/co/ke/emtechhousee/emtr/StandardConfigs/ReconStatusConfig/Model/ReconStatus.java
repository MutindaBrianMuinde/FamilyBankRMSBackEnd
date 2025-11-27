package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonIgnore;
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
import java.util.regex.Pattern;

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

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false, length = 50)
    private OperationType operationType;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_category", nullable = false, length = 50)
    private RuleCategory ruleCategory;

    @Column(name = "field_a", nullable = false)
    private String fieldA;

    @Column(name = "operator", nullable = false)
    private String operator;

    @Column(name = "field_b")
    private String fieldB;

    @Column(name = "literal_value")
    private String literalValue;

    @Column(name = "priority", nullable = false)
    private Integer priority;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", referencedColumnName = "id", nullable = false)
    @JsonBackReference
    private ModuleType moduleType;

    @Transient
    @JsonIgnore
    private Pattern cachedPattern;

    public Pattern getCachedPattern() {
        if (this.cachedPattern == null && this.operator != null) {
            this.cachedPattern = Pattern.compile(this.operator);
        }
        return this.cachedPattern;
    }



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


    public enum OperationType {
        DATE_COMPARISON,
        TEXT_PREFIX,
        TEXT_SUFFIX,
        TEXT_CONTAINS,
        TEXT_EQUALS,
        TEXT_NOT_EQUALS,
        REGEX_PATTERN_MATCH,
        NUMERIC_COMPARISON,
    }

    public enum RuleCategory {
        SOURCE,
        DESTINATION,
        SOURCE_VS_SOURCE,
        DESTINATION_VS_DESTINATION,
        SOURCE_VS_DESTINATION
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

}
