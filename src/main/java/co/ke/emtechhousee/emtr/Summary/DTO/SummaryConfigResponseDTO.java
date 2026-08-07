package co.ke.emtechhousee.emtr.Summary.DTO;

import lombok.Data;
import java.util.Date;

@Data
public class SummaryConfigResponseDTO {

    private Long id;
    private Long moduleTypeId;
    private Object summaryComputationTree;
    private Object customBalances;
    private Object balances;
    private Object statuses;
    private Object movementSection;
    private Boolean isActive;
    private String submissionSource;
    private String summaryScope;
    private String branchMode;
    private Long glMaintenanceId;
    private java.util.List<Long> glMaintenanceIds;
    private Object headerConfig;
    private String headerOrientation;
    private String createdBy;
    private Date createdAt;
    private String updatedBy;
    private Date updatedAt;
}
