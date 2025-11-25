package co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.models;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Rule execution details
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RuleExecutionDetail {
    private Long ruleId;
    private String ruleName;
    private int priority;
    private List<String> sourceAColumns;
    private List<String> sourceBColumns;
    private BigDecimal tolerance;
    private int recordsMatched;
    private boolean executed;
    private String executionMessage;
}