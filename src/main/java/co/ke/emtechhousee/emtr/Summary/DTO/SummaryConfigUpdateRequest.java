package co.ke.emtechhousee.emtr.Summary.DTO;

import lombok.Data;
import java.util.Map;

@Data
public class SummaryConfigUpdateRequest {
    private Long moduleTypeId;
    private Map<String, Object> summaryComputationTree;
    private String customBalances;
    private Boolean isActive;
}
