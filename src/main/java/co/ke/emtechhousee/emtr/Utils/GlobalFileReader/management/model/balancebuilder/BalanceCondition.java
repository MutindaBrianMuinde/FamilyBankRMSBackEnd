package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionMatchType;
import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;

import java.io.Serializable;

@Entity
@Table(name = "balance_condition", indexes = {
        @Index(name = "idx_balance_condition_rule", columnList = "balance_rule_id")
})
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BalanceCondition implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "column_index", nullable = false)
    private Integer columnIndex;

    @Enumerated(EnumType.STRING)
    @Column(name = "match_type", nullable = false, length = 20)
    private ConditionMatchType matchType;

    @Column(name = "value", length = 500)
    private String value;

    @Column(name = "regex_pattern", length = 500)
    private String regexPattern;

    @Column(name = "regex_flags", length = 10)
    private String regexFlags;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "balance_rule_id", foreignKey = @ForeignKey(name = "fk_condition_balance_rule"))
    @JsonBackReference("balanceRule-conditions")
    private BalanceRule balanceRule;

    @Version
    private Long version;
}
