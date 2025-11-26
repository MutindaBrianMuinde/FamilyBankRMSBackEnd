package co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.models;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Response DTO for simulation
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SimulationResponseDTO {
    private Long moduleTypeId;
    private String moduleName;
    private Long matchingConfigId;
    private String matchingConfigName;
    private String sourceA;
    private String sourceB;
    private SimulationSummary summary;
    private List<MatchResult> matchedRecords;
    private List<UnmatchedRecord> unmatchedSourceA;
    private List<UnmatchedRecord> unmatchedSourceB;
    private List<RuleExecutionDetail> ruleExecutionDetails;
}