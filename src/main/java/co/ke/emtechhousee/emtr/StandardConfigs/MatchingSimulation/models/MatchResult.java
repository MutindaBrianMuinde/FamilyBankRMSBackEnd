package co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.models;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Matched record details
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchResult {
    private String matchId;
    private Map<String, Object> sourceARecord;
    private Map<String, Object> sourceBRecord;
    private String matchedByRule;
    private int rulePriority;
    private List<String> matchedColumns;
    private BigDecimal variance;
    private boolean withinTolerance;
}