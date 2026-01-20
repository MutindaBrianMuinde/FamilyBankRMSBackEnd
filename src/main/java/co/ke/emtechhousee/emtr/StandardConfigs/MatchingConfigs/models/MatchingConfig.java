package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models;

import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.DuplicateKeysIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;

import com.fasterxml.jackson.annotation.JsonIgnore;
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
import java.util.*;

@Entity
@Table(name = "matching_config")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchingConfig {

    @Id
    private Long id;

    @Column(name = "matching_config_name", nullable = false)
    private String matchingConfigName;

    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "id")
    private ModuleType moduleType;

    @OneToMany(mappedBy = "matchingConfig", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<MatchingRuleConfig> matchingRuleConfigs = new ArrayList<>();

    @OneToMany(mappedBy = "matchingConfig", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<TransactionPairIdentifier> transactionPairIdentifiers = new ArrayList<>();

    @OneToOne(fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true, mappedBy = "matchingConfig")
    private DuplicateKeysIdentifier duplicateKeysIdentifier;
    @OneToMany(mappedBy = "matchingConfig", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ChargeIdentifier> chargeIdentifiers = new ArrayList<>();


    @Column(nullable = false)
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


