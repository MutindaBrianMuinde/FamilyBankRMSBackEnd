package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "matching_rule_config")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchingRuleConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "matching_rule_name", nullable = false)
    private String matchingRuleName;

    @Column(name = "source_column", nullable = false)
    private String sourceColumn;

    @Column(name = "destination_column", nullable = false)
    private String destinationColumn;

    @Column(name = "value")
    private String value;

    @Column(name = "group")
    private Integer group;

    @Enumerated(EnumType.STRING)
    @Column(name = "operator", nullable = false, length = 50)
    private Operator operator;

    @Column(name = "tolerance", precision = 18, scale = 4)
    private BigDecimal tolerance;

    @Column(name = "priority", nullable = false)
    private Integer priority;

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
}