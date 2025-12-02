package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.util.regex.Pattern;

@Entity
@Table(name = "status_conditions")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StatusCondition {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recon_status_id", referencedColumnName = "id", nullable = false)
    @JsonBackReference
    private ReconStatus reconStatus;

    @Column(name = "sequence_order", nullable = false)
    private Integer sequenceOrder;

    @Enumerated(EnumType.STRING)
    @Column(name = "operation_type", nullable = false, length = 50)
    private ReconStatus.OperationType operationType;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_category", nullable = false, length = 50)
    private ReconStatus.ConditionCategory conditionCategory;

    @Column(name = "field_a", nullable = false)
    private String fieldA;

    @Column(name = "operator", nullable = false)
    private String operator;

    @Column(name = "field_b")
    private String fieldB;

    @Column(name = "literal_value")
    private String literalValue;

    @Transient
    @JsonIgnore
    private Pattern cachedPattern;


    public Pattern getCachedPattern() {
        if (this.cachedPattern == null && this.operator != null) {
            this.cachedPattern = Pattern.compile(this.operator);
        }
        return this.cachedPattern;
    }
}
