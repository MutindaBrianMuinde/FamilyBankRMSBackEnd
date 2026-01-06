package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRFiletypeConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.ConditionLogic;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.RuleType;
import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "reference_rules")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReferenceRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(name = "fallback_value", length = 128)
    private String fallbackValue;

    @Column(name = "priority_order", nullable = false)
    private Integer priorityOrder = 0;

    @Column(name = "rule_type")
    @Enumerated(EnumType.STRING)
    private RuleType type;

    @Column(columnDefinition = "JSON")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<RuleCondition> conditions = new ArrayList<>();

    @Column(name = "condition_logic")
    @Enumerated(EnumType.STRING)
    private ConditionLogic conditionLogic = ConditionLogic.AND;

    @Column(nullable = false)
    private Integer colIndex;

    // Position-based extraction (for fixed-width files)
    private Integer startPosition;  // Start character position (0-based)
    private Integer endPosition;    // End character position (exclusive)

    //Regex
    private String regex;
    private String flags;
    private Integer captureGroup = 1;

    //substring type
    private Integer substrStart;
    private Integer substrLen;
    private Boolean trimResult = true;

    //combine rule
    @ElementCollection
    @CollectionTable(name = "combine_rule_columns", joinColumns = @JoinColumn(name = "rule_id"))
    @Column(name = "col_index")
    private List<Integer> cols = new ArrayList<>();

    private String valueSeparator = "";
    private String prefix;
    private String suffix;

    // THE REQUIRED MAPPING
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pipeline_id", nullable = false)
    @JsonIgnore
    private ReferencePipeline pipeline;

}
