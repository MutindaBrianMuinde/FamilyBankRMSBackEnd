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
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.DailySettlementSummaryRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImtSettlementService {

    private final MoneyGramDailyActivityFileReader mgActivityReader;
    private final MoneyGramDailySummaryFileReader mgSummaryReader;
    private final WesternUnionDailyActivityFileReader wuActivityReader;
    private final WesternUnionCommissionFileReader wuCommissionReader;
    private final WesternUnionSummaryFileReader wuSummaryReader;

    private final MoneyGramSettlementEngine mgSettlementEngine;
    private final WesternUnionSettlementEngine wuSettlementEngine;

    private final MgMonthlyReportService mgMonthlyReportService;
    private final WuMonthlyReportService wuMonthlyReportService;

    private final GlMaintenanceRepository glMaintenanceRepository;
    private final DailySettlementSummaryRepository dailySettlementSummaryRepository;
    private final SettlementRepository settlementRepository;

    public String settleMoneygram(ImtSettleRequest request) {
        Long glId = request.getGlMaintenanceId();
        String reconDate = request.getReconDate();

        log.info("[MG] Starting settlement for glId={}, date={}", glId, reconDate);

        List<MoneyGramTransactionRecord> activity =
                mgActivityReader.readMoneyGramActivityFiles(SourceType.SETTLEMENT, glId, reconDate);
        List<MoneyGamDailySummaryRecord> summary =
                mgSummaryReader.readMoneyGramDailySummaryFiles(SourceType.SUMMARY, glId, reconDate);

        // Save individual transactions
        mgSettlementEngine.settleMoneygram(activity, summary, reconDate, glId);

        // Save daily aggregate
        saveMgDailySummary(activity, summary, glId, reconDate);

        return "MoneyGram settlement completed for " + reconDate;
    }

    public String settleWesternUnion(ImtSettleRequest request) {
        Long glId = request.getGlMaintenanceId();
        String reconDate = request.getReconDate();

        List<WesternUnionActivityRecord> activity =
                wuActivityReader.readWesternUnionActivityFiles(SourceType.SETTLEMENT, glId, reconDate);
        List<WesternUnionCommissionRecord> commission =
                wuCommissionReader.readWesternUnionCommissionFiles(SourceType.COMMISSION, glId, reconDate);
        List<WesternUnionSummaryRecord> summary =
                wuSummaryReader.readWesternUnionSummaryFiles(SourceType.SUMMARY, glId, reconDate);

        // Save individual transactions
        wuSettlementEngine.settleWesternUnion(activity, commission, summary, reconDate, glId);

        // Save daily aggregate
        saveWuDailySummary(activity, commission, summary, glId, reconDate);

        return "Western Union settlement completed for " + reconDate;
    }


    public byte[] generateMonthlyReport(ImtReportRequest req) {
        Long glId = req.getGlMaintenanceId();
        LocalDate refDate = LocalDate.parse(req.getReconDate());
        YearMonth ym = YearMonth.from(refDate);
        String yearMonth = ym.toString();            // "yyyy-MM"

        // Date range: first day → last day of the month
        Date from = Date.valueOf(ym.atDay(1));
        Date to = Date.valueOf(ym.atEndOfMonth());

        log.info("[{}] Building monthly report from DB for glId={}, month={}",
                req.getImtType(), glId, yearMonth);

        // Resolve moduleTypeId to look up SettlementGlConfig accounts
        GlMaintenance gl = glMaintenanceRepository.findById(glId)
                .orElseThrow(() -> new IllegalArgumentException("GL Maintenance not found: " + glId));
        Long moduleTypeId = gl.getModuleType().getId();

        List<Settlements> rows = settlementRepository.findByGlIdAndDateRange(glId, from, to);
        List<DailySettlementSummary> summaries = dailySettlementSummaryRepository
                .findByGlMaintenance_IdAndSettlementDateBetweenOrderBySettlementDateAsc(glId, from, to);

        log.info("[{}] DB rows={}, summaryDays={}", req.getImtType(), rows.size(), summaries.size());

        if ("WESTERN_UNION".equalsIgnoreCase(req.getImtType())) {
            return wuMonthlyReportService.buildMonthlyReportFromDb(rows, summaries, yearMonth, moduleTypeId);
        } else {
            return mgMonthlyReportService.buildMonthlyReportFromDb(rows, summaries, yearMonth, moduleTypeId);
        }
    }

    private void saveMgDailySummary(List<MoneyGramTransactionRecord> activity,
                                    List<MoneyGamDailySummaryRecord> summary,
                                    Long glId, String reconDate) {
        try {
            LocalDate date = LocalDate.parse(reconDate);
            Date sqlDay = Date.valueOf(date);

            GlMaintenance gl = glMaintenanceRepository.findById(glId)
                    .orElseThrow(() -> new IllegalArgumentException("GL Maintenance not found: " + glId));
            MgDailySummaryData data = mgMonthlyReportService.computeDailySummary(activity, summary, date, gl.getModuleType().getId());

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
        } catch (Exception e) {
            log.error("[MG] Failed to save SettDailySummary for {}: {}", reconDate, e.getMessage(), e);
            throw new RuntimeException("Something went wrong while procesisng the settlement. please contact system admin for assistance");
        }
    }

    private void saveWuDailySummary(List<WesternUnionActivityRecord> activity,
                                    List<WesternUnionCommissionRecord> commission,
                                    List<WesternUnionSummaryRecord> summary,
                                    Long glId, String reconDate) {
        try {
            LocalDate date = LocalDate.parse(reconDate);
            Date sqlDay = Date.valueOf(date);

            GlMaintenance gl = glMaintenanceRepository.findById(glId)
                    .orElseThrow(() -> new IllegalArgumentException("GL Maintenance not found: " + glId));
            WuDailySummaryData data =
                    wuMonthlyReportService.computeDailySummary(activity, commission, summary, date, gl.getModuleType().getId());

            DailySettlementSummary entity = dailySettlementSummaryRepository
                    .findByGlMaintenance_IdAndSettlementDate(glId, sqlDay)
                    .orElseGet(() -> DailySettlementSummary.builder()
                            .settlementDate(sqlDay)
                            .glMaintenance(gl)
                            .moduleType(gl.getModuleType())
                            .build());

            entity.setReceiveSett(data.getReceiveSett());
            entity.setExciseDuty(data.getExciseDuty());
            entity.setCommission(data.getCommsTotal());
            entity.setMktShare(data.getMktShare());
            entity.setSendSett(data.getSendSett());
            entity.setLocTotal(data.getLocTotal());

            dailySettlementSummaryRepository.save(entity);
        } catch (Exception e) {
            log.error("[WU] Failed to save SettDailySummary for {}: {}", reconDate, e.getMessage(), e);
            throw new RuntimeException("Something went wrong while procesisng the settlement. please contact system admin for assistance");
        }
    }
}
