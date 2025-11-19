package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.ConditionLogic;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.RuleType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.subtypes.*;
import com.fasterxml.jackson.annotation.*;
import io.hypersistence.utils.hibernate.type.json.JsonType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Type;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "reference_rules")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "rule_type", discriminatorType = DiscriminatorType.STRING, length = 20)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
@JsonTypeInfo(
        use = JsonTypeInfo.Id.NAME,
        property = "type",
        visible = true
)
@JsonSubTypes({
        @JsonSubTypes.Type(value = DirectRule.class,       name = "direct"),
        @JsonSubTypes.Type(value = RegexRule.class,        name = "regex"),
        @JsonSubTypes.Type(value = SubstringRule.class,    name = "substring"),
        @JsonSubTypes.Type(value = CombineRule.class,      name = "combine"),
        @JsonSubTypes.Type(value = ConstantRule.class,     name = "constant")
        // Add more as needed: db, cross, etc.
})
public abstract class ReferenceRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 128)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false, insertable = false, updatable = false)
    private RuleType type;

    @Column(name = "fallback_value", length = 128)
    private String fallbackValue;

    @Column(name = "priority_order", nullable = false)
    private Integer priorityOrder = 0;

    @Type(JsonType.class)
    @Column(columnDefinition = "JSON")
    private List<RuleCondition> conditions = new ArrayList<>();

    @Column(name = "condition_logic")
    @Enumerated(EnumType.STRING)
    private ConditionLogic conditionLogic = ConditionLogic.AND;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pipeline_id", nullable = false)
    @JsonBackReference
    private ReferencePipeline pipeline;

    // Helper
    public void addCondition(RuleCondition condition) {
        this.conditions.add(condition);
    }
}
