package co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "matching_rule_config")
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@Builder
public class TransactionPairIdentifier {
    @Id
    private Long id;

    private Operator operator;

    private String sourceColumn;

    private String destinationColumn;

    @ManyToOne(fetch = FetchType.LAZY)
    private MatchingRuleConfig matchingRuleConfig;

    private Integer priority;



}
