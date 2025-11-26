package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import io.hypersistence.utils.hibernate.type.json.JsonType;
import org.hibernate.annotations.Type;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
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
    @JoinColumn(name = "matching_config_id", nullable = false, foreignKey = @ForeignKey(name = "fk_matching_rule_config_matching_config"))
    private MatchingConfig matchingConfig;
    
    @Column(name = "matching_rule_name", nullable = false)
    private String matchingRuleName;
    
    @Type(value = JsonType.class)
    @Column(name = "source_columns", nullable = false, columnDefinition = "json")
    private List<String> sourceColumns;

    @Type(value = JsonType.class)
    @Column(name = "destination_columns", nullable = false, columnDefinition = "json")
    private List<String> destinationColumns;

    @Type(value = JsonType.class)
    @Column(name = "source_columns_tran_type", nullable = true, columnDefinition = "json")
    private List<String> sourceColumnsTranType;

    @Type(value = JsonType.class)
    @Column(name = "destination_columns_tran_type", nullable = true, columnDefinition = "json")
    private List<String> destinationColumnsTranType;
    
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