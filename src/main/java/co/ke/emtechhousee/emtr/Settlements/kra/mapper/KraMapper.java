package co.ke.emtechhousee.emtr.Settlements.kra.mapper;

import co.ke.emtechhousee.emtr.Settlements.kra.revenue.RevenueCollection;
import co.ke.emtechhousee.emtr.Settlements.kra.sweeping.SweepingSummary;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;

public class SweepingMapper {
    public SweepingSummary toSweepingSUmmary(TransactionRecord transactionRecord) {
        return SweepingSummary.builder()
                .taxCode(transactionRecord.getColumnF())
                .taxMapping(transactionRecord.getColumnG())
                .tranDate(transactionRecord.getTranDate())
                .build();
    }

    public RevenueCollection revenueCollection(TransactionRecord transactionRecord) {
        return RevenueCollection.builder()
                .taxObligation(transactionRecord.getColumnF())
                .taxCode(transactionRecord.getColumnG())
                .amount(transactionRecord.getColumnA())
                .tranDate(transactionRecord.getTranDate())
                .build();
    }
}
