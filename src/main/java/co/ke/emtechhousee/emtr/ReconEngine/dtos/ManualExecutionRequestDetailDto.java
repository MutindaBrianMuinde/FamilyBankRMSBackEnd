package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.models.ManualExecutionRequest;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualExecutionRequestDetailDto {
    private Long id;
    private Long glId;
    private String glName;
    private String glNumber;
    private Date reconDate;
    private ManualExecutionRequest.ActionType action;
    private ManualExecutionRequest.ManualMatchStatus status;
    private String reason;
    private String createdBy;
    private Date createdAt;
    private String reviewedBy;
    private Date reviewedAt;
    private String reviewComments;
    private BigDecimal coreTotal;
    private BigDecimal thirdPartyTotal;
    private BigDecimal variance;
    private BigDecimal tolerance;
    private ManualExecutionRequest.MatchingType matchingType;
    private Integer coreTransactionCount;
    private Integer thirdPartyTransactionCount;
    private List<TransactionDetailDto> transactions;
}
