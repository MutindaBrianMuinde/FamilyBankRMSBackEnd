package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.ConditionLogic;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.RuleType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReferenceRuleRequest {
    private Long id;
    private String name;
    private RuleType type;
    private String fallbackValue;
    private Integer priorityOrder = 0;
    private Integer colIndex; // single rule column pick
    private ConditionLogic conditionLogic;

    // Position-based extraction (for fixed-width files)
    private Integer startPosition;  // Start character position (0-based)
    private Integer endPosition;    // End character position (exclusive)

    //General for contains and mapping column
    private String value; // for contains, not_contains

    //combine cols rules
    private List<Integer> cols;
    private String separator;
    private String prefix;
    private String suffix;
    private String combineSource;
    private List<String> mappedColumns;

    //regex rules conditions
    private String regex;
    private String flags;
    private Integer captureGroup;

    //for substrings
    private Integer substrStart;
    private Integer substrLen;
    private Boolean trimResult;

    //XML extraction
    private String xmlPath;
    private String attributeName;
    private List<String> xmlPaths;  // For COMBINE rules with multiple XML paths

    //rule conditions
    private List<RuleConditionRequest> conditions;

    // Post-extraction transforms applied to the regex result (REGEX rules only, optional)
    private List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.PostTransform> postProcessSteps;

}
