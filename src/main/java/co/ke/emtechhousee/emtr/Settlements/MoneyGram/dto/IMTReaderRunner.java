package co.ke.emtechhousee.emtr.Settlements.MoneyGram.dto;

import co.ke.emtechhousee.emtr.Settlements.MoneyGram.MgMonthlyReportService;
import co.ke.emtechhousee.emtr.Settlements.MoneyGram.MoneyGramSettlementEngine;
import co.ke.emtechhousee.emtr.Settlements.WesternUnion.WesternUnionSettlementEngine;
import co.ke.emtechhousee.emtr.Settlements.WesternUnion.WuMonthlyReportService;
import co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto.WesternUnionActivityRecord;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders.ExcelReportWriter;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
public class IMTReaderRunner implements CommandLineRunner {

    /** Base output directory for all generated Excel reports. */
    private static final String REPORT_DIR = "/home/jamesmn/resource/bin/resources/reports/";

    private final MoneyGramDailyActivityFileReader mgActivityReader;
    private final MoneyGramDailySummaryFileReader mgSummaryReader;
    private final WesternUnionDailyActivityFileReader wuActivityReader;
    private final WesternUnionCommissionFileReader wuCommissionReader;
    private final WesternUnionSummaryFileReader wuSummaryReader;
    private final ExcelReportWriter excelReportWriter;
    private final MoneyGramSettlementEngine settlementEngine;
    private final MgMonthlyReportService mgMonthlyReportService;
    private final WesternUnionSettlementEngine wuSettlementEngine;
    private final WuMonthlyReportService wuMonthlyReportService;

    public IMTReaderRunner(MoneyGramDailyActivityFileReader mgActivityReader,
                           MoneyGramDailySummaryFileReader mgSummaryReader,
                           WesternUnionDailyActivityFileReader wuActivityReader,
                           WesternUnionCommissionFileReader wuCommissionReader,
                           WesternUnionSummaryFileReader wuSummaryReader,
                           ExcelReportWriter excelReportWriter,
                           MoneyGramSettlementEngine settlementEngine,
                           MgMonthlyReportService mgMonthlyReportService,
                           WesternUnionSettlementEngine wuSettlementEngine,
                           WuMonthlyReportService wuMonthlyReportService) {
        this.mgActivityReader       = mgActivityReader;
        this.mgSummaryReader        = mgSummaryReader;
        this.wuActivityReader       = wuActivityReader;
        this.wuCommissionReader     = wuCommissionReader;
        this.wuSummaryReader        = wuSummaryReader;
        this.excelReportWriter      = excelReportWriter;
        this.settlementEngine       = settlementEngine;
        this.mgMonthlyReportService = mgMonthlyReportService;
        this.wuSettlementEngine     = wuSettlementEngine;
        this.wuMonthlyReportService = wuMonthlyReportService;
    }

    @Override
    public void run(String... args) throws Exception {

        // ── MoneyGram settlement ─────────────────────────────────────────────
        String mgReconDate = "2026-03-09";

        List<MoneyGramTransactionRecord> mgActivity =
                mgActivityReader.readMoneyGramActivityFiles(SourceType.DESTINATION, 6L, mgReconDate);

        List<MoneyGamDailySummaryRecord> mgSummary =
                mgSummaryReader.readMoneyGramDailySummaryFiles(SourceType.BRIDGE, 6L, mgReconDate);

        // Raw reports (optional — for inspection)
//        excelReportWriter.write(mgActivity, REPORT_DIR + "moneygram_activity.xlsx");
//        excelReportWriter.write(mgSummary,  REPORT_DIR + "moneygram_summary.xlsx");

        // Reconcile totals → generate validated settlement report
        settlementEngine.settleMoneygram(
                mgActivity,
                mgSummary,
                mgReconDate,
                REPORT_DIR + "moneygram_settlement.xlsx");

        // Update the monthly accumulated workbook (Summary + per-day sheet)
        mgMonthlyReportService.updateMonthlyReport(
                mgActivity,
                mgSummary,
                mgReconDate,
                REPORT_DIR);

        // ── Western Union settlement ──────────────────────────────────────────
        String wuReconDate = "2026-03-10";

        List<WesternUnionActivityRecord> wuActivity =
                wuActivityReader.readWesternUnionActivityFiles(SourceType.SOURCE, 7L, wuReconDate);

        List<co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto.WesternUnionCommissionRecord> wuCommission =
                wuCommissionReader.readWesternUnionCommissionFiles(SourceType.DESTINATION, 7L, wuReconDate);

        List<co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto.WesternUnionSummaryRecord> wuSummary =
                wuSummaryReader.readWesternUnionSummaryFiles(SourceType.BRIDGE, 7L, wuReconDate);

        // Raw reports (optional — for inspection)
//        excelReportWriter.write(wuActivity,    REPORT_DIR + "wu_activity.xlsx");
//        excelReportWriter.write(wuCommission,  REPORT_DIR + "wu_commission.xlsx");
//        excelReportWriter.write(wuSummary,     REPORT_DIR + "wu_summary.xlsx");

        // Reconcile totals → generate validated WU settlement report
        wuSettlementEngine.settleWesternUnion(
                wuActivity,
                wuCommission,
                wuSummary,
                wuReconDate,
                REPORT_DIR + "wu_settlement.xlsx");

        // Update the monthly accumulated workbook (Summary + per-day sheet)
        wuMonthlyReportService.updateMonthlyReport(
                wuActivity,
                wuCommission,
                wuSummary,
                wuReconDate,
                REPORT_DIR);
    }
}
