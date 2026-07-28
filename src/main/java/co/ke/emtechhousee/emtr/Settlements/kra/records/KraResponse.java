package co.ke.emtechhousee.emtr.Settlements.kra.records;

import java.math.BigDecimal;
import java.util.List;

public record KraResponse(

        List<RevenueCollection> iTaxReports,
        List<RevenueCollection> customReports,
//        List<SweepingSummary> sweepingSummaryList,
//        List<SweepingSummary> customsTransactionsSummaryList,
        List<CbkAccount> cbkAccounts,
        List<PrnBreakDown> prnBreakDowns,
        BigDecimal totalCustoms,
        BigDecimal totalItax,
        BigDecimal totalSweepingSummary

)
{
}
