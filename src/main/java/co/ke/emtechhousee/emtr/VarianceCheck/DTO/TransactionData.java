package co.ke.emtechhousee.emtr.VarianceCheck.DTO;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

@Getter
@NoArgsConstructor
public class TransactionData {
    private List<Transactions> sourceTransactions = Collections.emptyList();
    private List<Transactions> destTransactions = Collections.emptyList();
    private List<Transactions> carriedForwardTransactions = Collections.emptyList();

    public void setSourceTransactions(List<Transactions> txs) { this.sourceTransactions = txs; }

    public void setDestTransactions(List<Transactions> txs) { this.destTransactions = txs; }

    public void setCarriedForwardTransactions(List<Transactions> txs) {
        this.carriedForwardTransactions = txs;
    }
}
