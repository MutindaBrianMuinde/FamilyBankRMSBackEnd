package co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.models;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Summary statistics
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SimulationSummary {
    private int totalSourceARecords;
    private int totalSourceBRecords;
    private int matchedRecords;
    private int unmatchedSourceARecords;
    private int unmatchedSourceBRecords;
    private BigDecimal matchPercentage;
    private int rulesApplied;
}