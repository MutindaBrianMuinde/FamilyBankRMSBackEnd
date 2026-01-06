package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;

import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.TransactionPairIdentifier;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "matching_config")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MatchingConfig {
    @Id
    private Long id;

    @Column(name = "matching_config_name", nullable = false)
    private String matchingConfigName;

    @OneToOne
    @MapsId
    @JoinColumn(name = "id")
    @JsonIgnore
    private ModuleType moduleType;

    @OneToMany(targetEntity = MatchingRuleConfig.class, fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "matching_config_fk", referencedColumnName = "id")
    private List<MatchingRuleConfig> matchingRuleConfigs;

    @OneToMany(targetEntity = TransactionPairIdentifier.class, fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "matching_config_fk", referencedColumnName = "id")
    private List<TransactionPairIdentifier> transactionPairIdentifiers;
    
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