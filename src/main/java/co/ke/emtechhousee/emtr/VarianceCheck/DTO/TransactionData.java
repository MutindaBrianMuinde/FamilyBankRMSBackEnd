package co.ke.emtechhousee.emtr.VarianceCheck.DTO;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

@Getter
@NoArgsConstructor
public class TransactionData {
    private List<TransactionRecord> sourceTransactions = Collections.emptyList();
    private List<TransactionRecord> destTransactions = Collections.emptyList();
    private List<Transactions> carriedForwardTransactions = Collections.emptyList();

    public void setSourceTransactions(List<TransactionRecord> txs) { this.sourceTransactions = txs; }

    public void setDestTransactions(List<TransactionRecord> txs) { this.destTransactions = txs; }

    public void setCarriedForwardTransactions(List<Transactions> txs) {
        this.carriedForwardTransactions = txs;
    }
}
