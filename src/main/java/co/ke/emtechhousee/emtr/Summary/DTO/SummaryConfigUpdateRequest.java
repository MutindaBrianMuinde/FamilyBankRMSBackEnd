package co.ke.emtechhousee.emtr.Summary.DTO;

import lombok.Data;
import java.util.Map;

@Data
public class SummaryConfigUpdateRequest {
    private Long id;
    private Long moduleTypeId;
    private Map<String, Object> summaryComputationTree;
    private Boolean isActive;
}

