package co.ke.emtechhousee.emtr.Summary.DTO;

import lombok.Data;
import java.util.List;
import java.util.Map;

@Data
public class SummaryConfigUpdateRequest {
    private Long moduleTypeId;
    private Map<String, Object> summaryComputationTree;
    private Map<String, Object> customBalances;
    private List<Map<String, Object>> balances;
    private List<Map<String, Object>> statuses;
    private Boolean isActive;
}
