package co.ke.emtechhousee.emtr.Settlements.MoneyGram.dto;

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

    public IMTReaderRunner(MoneyGramDailyActivityFileReader mgActivityReader,
                           MoneyGramDailySummaryFileReader mgSummaryReader,
                           WesternUnionDailyActivityFileReader wuActivityReader,
                           WesternUnionCommissionFileReader wuCommissionReader,
                           WesternUnionSummaryFileReader wuSummaryReader,
                           ExcelReportWriter excelReportWriter) {
        this.mgActivityReader     = mgActivityReader;
        this.mgSummaryReader      = mgSummaryReader;
        this.wuActivityReader     = wuActivityReader;
        this.wuCommissionReader   = wuCommissionReader;
        this.wuSummaryReader      = wuSummaryReader;
        this.excelReportWriter    = excelReportWriter;
    }

    @Override
    public void run(String... args) throws Exception {
<<<<<<< HEAD
//        filesReader.readMoneyGramActivityFiles(SourceType.DESTINATION, 6l, "2026-03-09");
//        summayFileReader.readMoneyGramDailySummaryFiles(SourceType.BRIDGE, 6l, "2026-03-09");
//        westernUnionFileReader.readWesternUnionActivityFiles(SourceType.SOURCE, 7l, "2026-03-10");
//        westernUnionCommissionFileReader.readWesternUnionCommissionFiles(SourceType.DESTINATION, 7l, "2026-03-10");
//        westernUnionSummaryFileReader.readWesternUnionSummaryFiles(SourceType.BRIDGE, 7l, "2026-03-10");
=======

        // ── MoneyGram activity ───────────────────────────────────────────────
//        List<MoneyGramTransactionRecord> mgActivity =
//                mgActivityReader.readMoneyGramActivityFiles(SourceType.DESTINATION, 6L, "2026-03-09");
//        excelReportWriter.write(mgActivity, REPORT_DIR + "moneygram_activity.xlsx");

        // ── MoneyGram daily summary ──────────────────────────────────────────
//        List<MoneyGamDailySummaryRecord> mgSummary =
//                mgSummaryReader.readMoneyGramDailySummaryFiles(SourceType.BRIDGE, 6L, "2026-03-09");
//        excelReportWriter.write(mgSummary, REPORT_DIR + "moneygram_summary.xlsx");

        // ── Western Union daily activity ─────────────────────────────────────
//        List<WesternUnionActivityRecord> wuActivity =
//                wuActivityReader.readWesternUnionActivityFiles(SourceType.SOURCE, 7L, "2026-03-10");
//        excelReportWriter.write(wuActivity, REPORT_DIR + "wu_activity.xlsx");

        // ── Western Union commission ─────────────────────────────────────────
//        List<WesternUnionCommissionRecord> wuCommission =
//                wuCommissionReader.readWesternUnionCommissionFiles(SourceType.DESTINATION, 7L, "2026-03-10");
//        excelReportWriter.write(wuCommission, REPORT_DIR + "wu_commission.xlsx");

        // ── Western Union summary ────────────────────────────────────────────
//        List<WesternUnionSummaryRecord> wuSummary =
//                wuSummaryReader.readWesternUnionSummaryFiles(SourceType.BRIDGE, 7L, "2026-03-10");
//        excelReportWriter.write(wuSummary, REPORT_DIR + "wu_summary.xlsx");
>>>>>>> c9846e963c5cf457a6694a6709c1927e52cfaa67
    }
}
