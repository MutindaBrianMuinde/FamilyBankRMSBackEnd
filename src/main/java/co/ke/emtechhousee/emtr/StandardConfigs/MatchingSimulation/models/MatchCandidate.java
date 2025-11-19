package co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.models;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Match candidate during processing
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchCandidate {
    private int sourceAIndex;
    private int sourceBIndex;
    private Map<String, Object> sourceARecord;
    private Map<String, Object> sourceBRecord;
    private List<String> matchedColumns;
    private BigDecimal variance;
    private boolean withinTolerance;
}