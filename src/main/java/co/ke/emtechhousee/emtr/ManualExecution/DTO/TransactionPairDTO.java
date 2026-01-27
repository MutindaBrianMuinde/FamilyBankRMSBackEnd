package co.ke.emtechhousee.emtr.ManualExecution.DTO;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransactionPairDTO {
    private Long leftTransactionId;
    private Long rightTransactionId;
}
