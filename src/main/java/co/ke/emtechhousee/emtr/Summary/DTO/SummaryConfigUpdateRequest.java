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
    private Map<String, Object> movementSection;
    private Boolean isActive;
    private String submissionSource;
    private String summaryScope;
    private String branchMode;
    private Long glMaintenanceId;
    private java.util.List<Long> glMaintenanceIds;
    private java.util.List<java.util.Map<String, Object>> headerConfig;
    private String headerOrientation;
}
