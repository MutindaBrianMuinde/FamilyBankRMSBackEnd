package co.ke.emtechhousee.emtr.Settlements.kra.mapper;

import co.ke.emtechhousee.emtr.Settlements.kra.Kra;
import co.ke.emtechhousee.emtr.Settlements.kra.KraBalances;
import co.ke.emtechhousee.emtr.Settlements.kra.enums.KraType;
import co.ke.emtechhousee.emtr.Settlements.kra.records.*;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

@Service
public class KraMapper {
    public SweepingSummary toSweepingSUmmary(TransactionRecord transactionRecord) {
        return SweepingSummary.builder()
                .taxCode(transactionRecord.getColumnF())
                .taxMapping(transactionRecord.getColumnG())
                .tranDate(transactionRecord.getTranDate())
                .amount(transactionRecord.getColumnA())
                .cbkAccount(transactionRecord.getColumnH())
                .build();
    }
    public SweepingSummary toSweepingSUmmary(Kra kra) {
        return SweepingSummary.builder()
                .taxCode(kra.getTaxCode())
                .taxMapping(kra.getTaxObligation())
                .tranDate(kra.getPostingDate().toString())
                .amount(kra.getAmount())
                .cbkAccount(kra.getCbkAccount())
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

    public CbkAccount toCbkAccount(TransactionRecord transactionRecord) {
        return CbkAccount.builder()
                .taxCode(transactionRecord.getColumnF())
                .obligationName(transactionRecord.getColumnG())
                .taxHead(transactionRecord.getColumnH())
                .system(transactionRecord.getColumnI())
                .centralBankAccountNane(transactionRecord.getColumnJ())
                .cbkAccountNumber(transactionRecord.getColumnK())

                .build();
    }

    public Kra fromRevenueCollectionToKra(RevenueCollection revenueCollection,Date targetDate,Long glId,KraType kraType) {
        return Kra.builder()
                .taxCode(revenueCollection.getTaxCode())
                .taxObligation(revenueCollection.getTaxObligation())
                .amount(revenueCollection.getAmount())
                .kraType(kraType)
                .cbkAccount(revenueCollection.getCbkAccount())
                .postingDate(targetDate)
                .glId(glId)
                .build();

    }

    public Kra fromSweepingSummaryToKra(SweepingSummary sweepingSummary,Date targetDate,Long glId) {
        return Kra.builder()
                .taxCode(sweepingSummary.getTaxCode())
                .taxObligation(sweepingSummary.getTaxMapping())
                .amount(sweepingSummary.getAmount())
                .kraType(KraType.CUSTOMS)
                .cbkAccount(sweepingSummary.getCbkAccount())
                .postingDate(targetDate)
                .glId(glId)
                .build();
    }

    public KraBalances toKraBalances( BigDecimal totalCustoms,
                                      BigDecimal totalItax,
                                      BigDecimal totalFbl,
                                      Date tranDate){
        return KraBalances.builder()
                .customsBalance(totalCustoms)
                .fblBalance(totalFbl)
                .incomeBalance(totalItax)
                .tranDate(tranDate)

                .build();

    }
    public GLBalance toGlBalance(Double totalBalance,
                                 SourceType sourceType,
                                 GlMaintenance glMaintenance,
                                 Date tranDate){
        return GLBalance.builder()
//                .customsBalance(totalCustoms)
//                .fblBalance(totalFbl)
//                .incomeBalance(totalItax)
//                .tranDate(tranDate)
                .glAccount(glMaintenance.getGlNumber())
                .glMaintenance(glMaintenance)
                .moduleType(glMaintenance.getModuleType())
                .reconDate(tranDate)
                .sourceType(sourceType)
//                .fileType()
//                .tag()
//                .fileConfig()
//                .openingBalance()
                .closingBalance(totalBalance)
                .settled(Boolean.TRUE)
                .build();

    }
    public PrnBreakDown toPrnBreakDown(TransactionRecord transactionRecord) {
        return PrnBreakDown.builder()
                .prn(transactionRecord.getColumnF())
                .taxCode(transactionRecord.getColumnG())
                .amount(transactionRecord.getColumnA())
                .build();
    }

    private DateRecord convertToDate(String date) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        LocalDate localDate =date==null?null: LocalDate.parse(date, formatter);

        assert localDate != null;
        return new DateRecord(localDate,Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant()));
    }

}
