package co.ke.emtechhousee.emtr.Settlements.kra.records;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.Settlements.kra.Kra;
import co.ke.emtechhousee.emtr.Settlements.kra.KraBalances;
import lombok.Builder;

import java.util.List;
@Builder
public record KraPostingFile(
        List<Transactions> exceptionSource,
        List<Transactions> exceptionDestination,
        List<Kra> kraPosting,
        KraBalances kraBalances
) {
}
