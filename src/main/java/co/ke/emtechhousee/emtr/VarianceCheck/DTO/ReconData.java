package co.ke.emtechhousee.emtr.VarianceCheck.DTO;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ReconData {
    private TransactionData transactionData;

    private BalanceData balanceData;
}
