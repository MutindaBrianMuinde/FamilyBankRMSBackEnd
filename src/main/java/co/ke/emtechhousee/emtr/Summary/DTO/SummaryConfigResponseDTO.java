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
    private Boolean isActive;
    private String createdBy;
    private Date createdAt;
    private String updatedBy;
    private Date updatedAt;
}
