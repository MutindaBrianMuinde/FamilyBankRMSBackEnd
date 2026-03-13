package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;

import java.math.BigDecimal;
import java.util.List;


public record PesalinkPostReconResult(
        List<Transactions> transactionsToPersist,
        BigDecimal newClosingBalance,
        boolean tailDetected,
        int cutoffSequenceNumber
) {}
