package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class TransactionSplitResult {
    private List<Transactions> unique;
    private List<Transactions> duplicates;
}

