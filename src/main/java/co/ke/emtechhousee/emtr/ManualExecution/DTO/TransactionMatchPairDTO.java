package co.ke.emtechhousee.emtr.ManualExecution.DTO;

import co.ke.emtechhousee.emtr.Utils.Analytics.TransactionDTO;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class TransactionMatchPairDTO {
    private TransactionDTO left;
    private TransactionDTO right;
    private String matchRef;

}
