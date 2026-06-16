package co.ke.emtechhousee.emtr.ManualExecution.DTO;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualMatchBatchResponseDTO {
    private Long id;
    private String batchId;
    private String action;
    private String moduleName;
    private String reconDate;
    private String requestedAt;
    private String reviewedAt;
    private String requestedBy;
    private String reviewedBy;
    private String reason;
    private String status;
    private Integer transactionCount;
}
