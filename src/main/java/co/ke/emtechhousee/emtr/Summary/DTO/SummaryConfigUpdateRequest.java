package co.ke.emtechhousee.emtr.Summary.DTO;

import lombok.Data;
import java.util.Map;

@Data
public class SummaryConfigUpdateRequest {
    private Long moduleTypeId;
    private Map<String, Object> summaryComputationTree;
    private Map<String, Object> customBalances;
    private Boolean isActive;
}
