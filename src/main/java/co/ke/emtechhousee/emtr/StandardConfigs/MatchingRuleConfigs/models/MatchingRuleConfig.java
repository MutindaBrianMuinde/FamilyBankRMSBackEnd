package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;


import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;


@Entity
@Table(name = "matching_rule_config")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchingRuleConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "matching_config_id", nullable = false)
    private MatchingConfig matchingConfig;

    @Column(nullable = false)
    private String matchingRuleName;

    private String sourceColumn;
    private String destinationColumn;

    @Enumerated(EnumType.STRING)
    private Operator operator;

    @OneToMany(mappedBy = "matchingRuleConfig", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    @OrderBy("priority ASC")
    private List<MatchCondition> matchConditions = new ArrayList<>();

    private String value;

    private Integer pairGroup;

    private BigDecimal tolerance;
    private Integer priority;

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
