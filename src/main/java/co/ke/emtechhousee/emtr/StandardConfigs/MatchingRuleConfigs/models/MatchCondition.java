package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "match_condition")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchCondition{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "matching_rule_config_id", nullable = false)
    private MatchingRuleConfig matchingRuleConfig;

    @Enumerated(EnumType.STRING)
    private SourceType appliedTo;

    private Boolean applyToSpecificColumn = false;

    private String columnName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MatchConditionOperator operator;

    private String conditionValue;

    private Boolean status = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LogicalOperator logicalOperator = LogicalOperator.AND;

    @Column(nullable = false)
    private Integer sequenceOrder;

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


}
