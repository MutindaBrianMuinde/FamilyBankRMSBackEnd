package co.ke.emtechhousee.emtr.Settlements.kra;

import co.ke.emtechhousee.emtr.Settlements.kra.records.CbkAccount;
import co.ke.emtechhousee.emtr.Settlements.kra.records.RevenueCollection;
import co.ke.emtechhousee.emtr.Settlements.kra.records.SweepingSummary;

import java.math.BigDecimal;
import java.util.List;

public record KraResponse(

        List<RevenueCollection> revenueCollectionList,
        List<SweepingSummary> sweepingSummaryList,
        List<CbkAccount> cbkAccounts,
        BigDecimal totalCustoms,
        BigDecimal totalItax,
        BigDecimal totalSweepingSummary

)
{
}
