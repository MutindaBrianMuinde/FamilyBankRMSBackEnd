package co.ke.emtechhousee.emtr.ManualExecution.DTO;

import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchAction;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualMatchRequestDTO {
    private Long moduleTypeId;
    private List<TransactionPairDTO> transactionPairs;
    private List<Long> transactionIds;
    private String reason;
    private ManualMatchAction manualMatchAction;
    private String manualMatchReconDate;

}
