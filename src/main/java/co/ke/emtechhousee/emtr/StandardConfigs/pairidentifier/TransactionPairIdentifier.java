package co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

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

    @Enumerated(EnumType.STRING)
    private Operator operator;

    private String sourceColumn;

    private String destinationColumn;

    @Column(name = "value")
    private String value;

    @Column(name = "group")
    private Integer group;

    private Boolean status = true;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    @PrePersist
    public void prePersist() {
        createdAt = LocalDateTime.now();
    }
}