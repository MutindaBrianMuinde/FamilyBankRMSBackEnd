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

    @Column(nullable = true)
    private Integer colIndex;

    // Position-based extraction (for fixed-width files)
    private Integer startPosition;  // Start character position (0-based)
    private Integer endPosition;    // End character position (exclusive)

    // XML path extraction (for XML files)
    @Column(name = "xml_path", length = 500)
    @com.fasterxml.jackson.annotation.JsonProperty("xmlPath")
    private String xmlPath;  // e.g., "BkTxCd.Prtry.Cd" or "Amount@currency"

    @Column(name = "attribute_name", length = 100)
    private String attributeName;  // For attribute extraction (e.g., "currency" from Amount@currency)

    //Regex
    private String regex;
    private String flags;
    private Integer captureGroup = 1;

    //substring type
    private Integer substrStart;
    private Integer substrLen;
    private Boolean trimResult = true;

    //combine rule
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "combine_rule_columns", joinColumns = @JoinColumn(name = "rule_id"))
    @Column(name = "col_index")
    private List<Integer> cols = new ArrayList<>();

    // XML combine paths
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "combine_rule_xml_paths", joinColumns = @JoinColumn(name = "rule_id"))
    @Column(name = "xml_path", length = 500)
    private List<String> xmlPaths = new ArrayList<>();

    private String valueSeparator = "";
    private String prefix;
    private String suffix;

    @Column(name = "combine_source", length = 32)
    private String combineSource = "INDICES";

    @Column(name = "combine_mapped_columns", columnDefinition = "JSON")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> mappedColumns = new ArrayList<>();

    // Post-extraction transforms (REGEX rules only — applied to the extracted value before returning)
    @Column(name = "post_process_steps", columnDefinition = "JSON")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<PostTransform> postProcessSteps = new ArrayList<>();

    // THE REQUIRED MAPPING
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pipeline_id", nullable = false)
    @JsonBackReference("pipeline-rules")
    private ReferencePipeline pipeline;

}
