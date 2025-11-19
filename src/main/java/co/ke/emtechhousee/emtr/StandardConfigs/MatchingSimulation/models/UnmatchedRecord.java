package co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.models;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;


// Unmatched record details
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UnmatchedRecord {
    private String recordId;
    private Map<String, Object> record;
    private String source; // "SOURCE_A" or "SOURCE_B"
    private List<String> reasonsNotMatched;
}