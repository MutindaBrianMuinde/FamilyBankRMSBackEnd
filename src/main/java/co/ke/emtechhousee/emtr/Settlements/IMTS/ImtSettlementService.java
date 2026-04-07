package co.ke.emtechhousee.emtr.Settlements.IMTS;

import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.MgMonthlyReportService;
import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.MoneyGramSettlementEngine;
import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MgDailySummaryData;
import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MoneyGamDailySummaryRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MoneyGramTransactionRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.WesternUnionSettlementEngine;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.WuMonthlyReportService;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionActivityRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionCommissionRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionSummaryRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WuDailySummaryData;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.ImtReportRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.ImtSettleRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.model.DailySettlementSummary;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.DailySettlementSummaryRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders.MoneyGramDailyActivityFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders.MoneyGramDailySummaryFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders.WesternUnionCommissionFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders.WesternUnionDailyActivityFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders.WesternUnionSummaryFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders.ExcelReportWriter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImtSettlementService {

    /** Default output directory for all generated Excel reports. */
    public static final String DEFAULT_REPORT_DIR = "/home/jamesmn/resource/bin/resources/reports/";

    // ── File readers ─────────────────────────────────────────────────────────
    private final MoneyGramDailyActivityFileReader mgActivityReader;
    private final MoneyGramDailySummaryFileReader  mgSummaryReader;
    private final WesternUnionDailyActivityFileReader wuActivityReader;
    private final WesternUnionCommissionFileReader   wuCommissionReader;
    private final WesternUnionSummaryFileReader      wuSummaryReader;

    // ── Engines ──────────────────────────────────────────────────────────────
    private final MoneyGramSettlementEngine    mgSettlementEngine;
    private final WesternUnionSettlementEngine wuSettlementEngine;

    // ── Monthly report services ───────────────────────────────────────────────
    private final MgMonthlyReportService mgMonthlyReportService;
    private final WuMonthlyReportService wuMonthlyReportService;

    // ── Repositories ─────────────────────────────────────────────────────────
    private final GlMaintenanceRepository   glMaintenanceRepository;
    private final DailySettlementSummaryRepository dailySettlementSummaryRepository;

    // ── Utilities ─────────────────────────────────────────────────────────────
    private final ExcelReportWriter excelReportWriter;


    public String settleMoneygram(ImtSettleRequest request) {
        Long   glId      = request.getGlMaintenanceId();
        String reconDate = request.getReconDate();
        String reportDir = resolveReportDir(request);

        log.info("[MG] Starting settlement for glId={}, date={}", glId, reconDate);

        List<MoneyGramTransactionRecord> activity =
                mgActivityReader.readMoneyGramActivityFiles(SourceType.DESTINATION, glId, reconDate);
        List<MoneyGamDailySummaryRecord> summary =
                mgSummaryReader.readMoneyGramDailySummaryFiles(SourceType.BRIDGE, glId, reconDate);

        mgSettlementEngine.settleMoneygram(
                activity, summary, reconDate, glId,
                reportDir + "moneygram_settlement.xlsx");

        // 3. Monthly workbook
        mgMonthlyReportService.updateMonthlyReport(activity, summary, reconDate, reportDir);

        // 4. Daily summary aggregate
        saveMgDailySummary(activity, summary, glId, reconDate);

        log.info("[MG] Settlement complete for glId={}, date={}", glId, reconDate);
        return "MoneyGram settlement completed for " + reconDate;
    }

    public String settleWesternUnion(ImtSettleRequest request) {
        Long   glId      = request.getGlMaintenanceId();
        String reconDate = request.getReconDate();
        String reportDir = resolveReportDir(request);

        log.info("[WU] Starting settlement for glId={}, date={}", glId, reconDate);


        List<WesternUnionActivityRecord>   activity =
                wuActivityReader.readWesternUnionActivityFiles(SourceType.SOURCE, glId, reconDate);
        List<WesternUnionCommissionRecord> commission =
                wuCommissionReader.readWesternUnionCommissionFiles(SourceType.DESTINATION, glId, reconDate);
        List<WesternUnionSummaryRecord>    summary =
                wuSummaryReader.readWesternUnionSummaryFiles(SourceType.BRIDGE, glId, reconDate);

        wuSettlementEngine.settleWesternUnion(
                activity, commission, summary, reconDate, glId,
                reportDir + "wu_settlement.xlsx");

        // 3. Monthly workbook
        wuMonthlyReportService.updateMonthlyReport(activity, commission, summary, reconDate, reportDir);

        // 4. Daily summary aggregate
        saveWuDailySummary(activity, commission, summary, glId, reconDate);

        log.info("[WU] Settlement complete for glId={}, date={}", glId, reconDate);
        return "Western Union settlement completed for " + reconDate;
    }

    public File generateActivityReport(ImtReportRequest req) {
        Long   id        = req.getGlMaintenanceId();
        String reconDate = req.getReconDate();
        String dir       = resolveReportDir(req.getReportDir());

        if ("WESTERN_UNION".equalsIgnoreCase(req.getImtType())) {
            log.info("[WU] Generating activity report for glId={}, date={}", id, reconDate);
            List<WesternUnionActivityRecord>   activity   =
                    wuActivityReader.readWesternUnionActivityFiles(SourceType.SOURCE, id, reconDate);
            List<WesternUnionCommissionRecord> commission =
                    wuCommissionReader.readWesternUnionCommissionFiles(SourceType.DESTINATION, id, reconDate);
            List<WesternUnionSummaryRecord>    summary    =
                    wuSummaryReader.readWesternUnionSummaryFiles(SourceType.BRIDGE, id, reconDate);

            File activityFile = excelReportWriter.write(activity,   dir + "wu_activity_"   + reconDate + ".xlsx");
            excelReportWriter.write(commission, dir + "wu_commission_" + reconDate + ".xlsx");
            excelReportWriter.write(summary,    dir + "wu_summary_"    + reconDate + ".xlsx");

            return activityFile;
        } else {
            log.info("[MG] Generating activity report for glId={}, date={}", id, reconDate);
            List<MoneyGramTransactionRecord> activity =
                    mgActivityReader.readMoneyGramActivityFiles(SourceType.DESTINATION, id, reconDate);
            List<MoneyGamDailySummaryRecord> summary  =
                    mgSummaryReader.readMoneyGramDailySummaryFiles(SourceType.BRIDGE, id, reconDate);

            excelReportWriter.write(summary,  dir + "mg_summary_"  + reconDate + ".xlsx");
            return excelReportWriter.write(activity, dir + "mg_activity_" + reconDate + ".xlsx");
        }
    }

    public File generateMonthlyReport(ImtReportRequest req) {
        Long   id        = req.getGlMaintenanceId();
        String reconDate = req.getReconDate();
        String dir       = resolveReportDir(req.getReportDir());

        if ("WESTERN_UNION".equalsIgnoreCase(req.getImtType())) {
            log.info("[WU] Generating monthly report for glId={}, date={}", id, reconDate);
            List<WesternUnionActivityRecord>   activity   =
                    wuActivityReader.readWesternUnionActivityFiles(SourceType.SOURCE, id, reconDate);
            List<WesternUnionCommissionRecord> commission =
                    wuCommissionReader.readWesternUnionCommissionFiles(SourceType.DESTINATION, id, reconDate);
            List<WesternUnionSummaryRecord>    summary    =
                    wuSummaryReader.readWesternUnionSummaryFiles(SourceType.BRIDGE, id, reconDate);
            return wuMonthlyReportService.updateMonthlyReport(activity, commission, summary, reconDate, dir);
        } else {
            log.info("[MG] Generating monthly report for glId={}, date={}", id, reconDate);
            List<MoneyGramTransactionRecord> activity =
                    mgActivityReader.readMoneyGramActivityFiles(SourceType.DESTINATION, id, reconDate);
            List<MoneyGamDailySummaryRecord> summary  =
                    mgSummaryReader.readMoneyGramDailySummaryFiles(SourceType.BRIDGE, id, reconDate);
            return mgMonthlyReportService.updateMonthlyReport(activity, summary, reconDate, dir);
        }
    }

    private void saveMgDailySummary(List<MoneyGramTransactionRecord> activity,
                                    List<MoneyGamDailySummaryRecord>  summary,
                                    Long glId, String reconDate) {
        try {
            LocalDate date   = LocalDate.parse(reconDate);
            Date      sqlDay = Date.valueOf(date);
            MgDailySummaryData data = mgMonthlyReportService.computeDailySummary(activity, summary, date);

            GlMaintenance gl = glMaintenanceRepository.findById(glId)
                    .orElseThrow(() -> new IllegalArgumentException("GL Maintenance not found: " + glId));

            // Upsert: one lump-sum row per day per GL maintenance
            DailySettlementSummary entity = dailySettlementSummaryRepository
                    .findByGlMaintenance_IdAndSettlementDate(glId, sqlDay)
                    .orElseGet(() -> DailySettlementSummary.builder()
                            .settlementDate(sqlDay)
                            .glMaintenance(gl)
                            .moduleType(gl.getModuleType())
                            .build());

            entity.setReceiveSett(data.getReceiveSett());
            entity.setExciseDuty(data.getExciseDuty());
            entity.setCommission(data.getCommission());
            entity.setMktShare(null);           // not applicable for MG
            entity.setSendSett(data.getSendSett());
            entity.setLocTotal(data.getLocTotal());

            dailySettlementSummaryRepository.save(entity);
            log.info("[MG] Saved/updated SettDailySummary for {}", reconDate);
        } catch (Exception e) {
            log.error("[MG] Failed to save SettDailySummary for {}: {}", reconDate, e.getMessage(), e);
        }
    }

    private void saveWuDailySummary(List<WesternUnionActivityRecord>   activity,
                                    List<WesternUnionCommissionRecord> commission,
                                    List<WesternUnionSummaryRecord>    summary,
                                    Long glId, String reconDate) {
        try {
            LocalDate date   = LocalDate.parse(reconDate);
            Date      sqlDay = Date.valueOf(date);
            WuDailySummaryData data =
                    wuMonthlyReportService.computeDailySummary(activity, commission, summary, date);

            GlMaintenance gl = glMaintenanceRepository.findById(glId)
                    .orElseThrow(() -> new IllegalArgumentException("GL Maintenance not found: " + glId));

            DailySettlementSummary entity = dailySettlementSummaryRepository
                    .findByGlMaintenance_IdAndSettlementDate(glId, sqlDay)
                    .orElseGet(() -> DailySettlementSummary.builder()
                            .settlementDate(sqlDay)
                            .glMaintenance(gl)
                            .moduleType(gl.getModuleType())
                            .build());

            entity.setReceiveSett(data.getReceiveSett());
            entity.setExciseDuty(data.getExciseDuty());
            entity.setCommission(data.getCommsTotal());  // 90 % of total commission
            entity.setMktShare(data.getMktShare());      // 10 % market share
            entity.setSendSett(data.getSendSett());
            entity.setLocTotal(data.getLocTotal());

            dailySettlementSummaryRepository.save(entity);
            log.info("[WU] Saved/updated SettDailySummary for {}", reconDate);
        } catch (Exception e) {
            log.error("[WU] Failed to save SettDailySummary for {}: {}", reconDate, e.getMessage(), e);
        }
    }

     private String resolveReportDir(ImtSettleRequest request) {
        return resolveReportDir(request.getReportDir());
    }

     private String resolveReportDir(String dir) {
        if (dir == null || dir.isBlank()) {
            dir = DEFAULT_REPORT_DIR;
        }
        return dir.endsWith("/") ? dir : dir + "/";
    }
}
