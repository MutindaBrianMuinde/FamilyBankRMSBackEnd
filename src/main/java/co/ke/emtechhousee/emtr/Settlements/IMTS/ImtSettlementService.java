package co.ke.emtechhousee.emtr.Settlements.IMTS;

import co.ke.emtechhousee.emtr.Settlements.IMTS.EngineResult;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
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
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders.*;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.Date;
import java.text.ParseException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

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
    private final ReconHelperMethods helperMethods;

    private final ReconMgtService reconMgtService;
    private final ReconMgtRepo reconMgtRepo;
    private final AuditTrailProvider audit;
    private final UserRepository userRepository;

    private String getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .map(u -> u.getFirstName() + " " + u.getLastName())
                .orElse(email);
    }

    public String settleMoneygram(ImtSettleRequest request) throws ParseException {
        Instant executionStartTime = Instant.now();
        Long glId = request.getGlMaintenanceId();
        String reconDate = request.getReconDate();
        java.util.Date processingDate = helperMethods.parseReconDate(reconDate);

        GlMaintenance glMaintenance = glMaintenanceRepository.findById(glId)
                .orElseThrow(() -> new IllegalArgumentException("GL Maintenance not found: " + glId));
        ModuleType moduleType = glMaintenance.getModuleType();

        // Guard: only allow initiation if no record exists, or the existing record is FAILED
        reconMgtRepo.findByModuleTypeAndReconDate(moduleType, processingDate).ifPresent(existing -> {
            if (ReconMgtStatus.COMPLETED.equals(existing.getStatus())) {
                audit.log("IMTS - MoneyGram", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("glId", glId, "date", reconDate, "module", moduleType.getModuleName(),
                                "reason", "Settlement already COMPLETED"),
                        "Settlement initiation blocked for " + reconDate + " - already COMPLETED");
                throw new ResourceValidationException(
                        "MoneyGram settlement for " + reconDate + " has already been completed. "
                        + "Rollback the settlement or contact system admin if reprocessing is required.");
            }
            if (ReconMgtStatus.IN_PROGRESS.equals(existing.getStatus())) {
                audit.log("IMTS - MoneyGram", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("glId", glId, "date", reconDate, "module", moduleType.getModuleName(),
                                "reason", "Settlement already IN_PROGRESS"),
                        "Settlement initiation blocked for " + reconDate + " - currently IN_PROGRESS");
                throw new ResourceValidationException(
                        "MoneyGram settlement for " + reconDate + " is currently in progress. "
                        + "Wait for it to complete or fail before re-initiating.");
            }
        });

        // Mark IN_PROGRESS — pass executionStartTime as endTime so Duration.between never receives null
        reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                executionStartTime, executionStartTime, ModuleType.ProcessType.SETTLEMENT, ReconMgtStatus.IN_PROGRESS, null);
        audit.log("IMTS - MoneyGram", AuditEventType.INITIATE, AuditEventStatus.IN_PROGRESS,
                Map.of("glId", glId, "date", reconDate, "module", moduleType.getModuleName()),
                "Settlement initiated by " + getCurrentUser() + " for " + reconDate);

        try {
            List<MoneyGramTransactionRecord> activity = mgActivityReader.readMoneyGramActivityFiles(SourceType.SETTLEMENT, glId, reconDate);
            List<MoneyGamDailySummaryRecord> summary = mgSummaryReader.readMoneyGramDailySummaryFiles(SourceType.SUMMARY, glId, reconDate);

            EngineResult mgResult = mgSettlementEngine.settleMoneygram(activity, summary, reconDate, glId);
            saveMgDailySummary(activity, summary, glId, reconDate, mgResult.fxVariance(), mgResult.pendingVariance());

            reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                    executionStartTime, Instant.now(), ModuleType.ProcessType.SETTLEMENT, ReconMgtStatus.COMPLETED, null);
            audit.log("IMTS - MoneyGram", AuditEventType.COMPLETE, AuditEventStatus.SUCCESS,
                    Map.of("glId", glId, "date", reconDate, "module", moduleType.getModuleName()),
                    "Settlement completed by " + getCurrentUser() + " for " + reconDate);

            return "MoneyGram settlement completed for " + reconDate;

        } catch (Exception e) {
            log.error("[MG] Settlement FAILED for glId={}, date={}: {}", glId, reconDate, e.getMessage(), e);
            audit.log("IMTS - MoneyGram", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                    Map.of("glId", glId, "date", reconDate, "module", moduleType.getModuleName(),
                            "error", String.valueOf(e.getMessage())),
                    "Settlement FAILED for " + reconDate + ": " + e.getMessage());
            try {
                reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                        executionStartTime, Instant.now(), ModuleType.ProcessType.SETTLEMENT, ReconMgtStatus.FAILED, null);
            } catch (Exception statusEx) {
                log.error("[MG] Could not persist FAILED status for glId={}, date={}: {}",
                        glId, reconDate, statusEx.getMessage(), statusEx);
            }
            throw e;
        }
    }

    public String settleWesternUnion(ImtSettleRequest request) throws ParseException {
        Instant executionStartTime = Instant.now();
        Long glId = request.getGlMaintenanceId();
        String reconDate = request.getReconDate();
        java.util.Date processingDate = helperMethods.parseReconDate(reconDate);

        GlMaintenance glMaintenance = glMaintenanceRepository.findById(glId)
                .orElseThrow(() -> new IllegalArgumentException("GL Maintenance not found: " + glId));
        ModuleType moduleType = glMaintenance.getModuleType();

        // Guard: only allow initiation if no record exists, or the existing record is FAILED
        reconMgtRepo.findByModuleTypeAndReconDate(moduleType, processingDate).ifPresent(existing -> {
            if (ReconMgtStatus.COMPLETED.equals(existing.getStatus())) {
                audit.log("IMTS - Western Union", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("glId", glId, "date", reconDate, "module", moduleType.getModuleName(),
                                "reason", "Settlement already COMPLETED"),
                        "Settlement initiation blocked for " + reconDate + " - already COMPLETED");
                throw new ResourceValidationException(
                        "Western Union settlement for " + reconDate + " has already been completed. "
                        + "Rollback the settlement or contact system admin if reprocessing is required.");
            }
            if (ReconMgtStatus.IN_PROGRESS.equals(existing.getStatus())) {
                audit.log("IMTS - Western Union", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("glId", glId, "date", reconDate, "module", moduleType.getModuleName(),
                                "reason", "Settlement already IN_PROGRESS"),
                        "Settlement initiation blocked for " + reconDate + " - currently IN_PROGRESS");
                throw new ResourceValidationException(
                        "Western Union settlement for " + reconDate + " is currently in progress. "
                        + "Wait for it to complete or fail before re-initiating.");
            }
        });

        // Mark IN_PROGRESS
        reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                executionStartTime, executionStartTime, ModuleType.ProcessType.SETTLEMENT, ReconMgtStatus.IN_PROGRESS, null);
        audit.log("IMTS - Western Union", AuditEventType.INITIATE, AuditEventStatus.IN_PROGRESS,
                Map.of("glId", glId, "date", reconDate, "module", moduleType.getModuleName()),
                "Settlement initiated by " + getCurrentUser() + " for " + reconDate);


        try {
            List<WesternUnionActivityRecord> activity = wuActivityReader.readWesternUnionActivityFiles(SourceType.SETTLEMENT, moduleType.getId(), glId, reconDate);
            List<WesternUnionCommissionRecord> commission = wuCommissionReader.readWesternUnionCommissionFiles(SourceType.COMMISSION, moduleType.getId(), glId, reconDate);
            List<WesternUnionSummaryRecord> summary = wuSummaryReader.readWesternUnionSummaryFiles(SourceType.SUMMARY, glId, reconDate);

            EngineResult wuResult = wuSettlementEngine.settleWesternUnion(activity, commission, summary, reconDate, glId);
            saveWuDailySummary(activity, commission, summary, glId, reconDate, wuResult.fxVariance(), wuResult.pendingVariance());

            reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                    executionStartTime, Instant.now(), ModuleType.ProcessType.SETTLEMENT, ReconMgtStatus.COMPLETED, null);
            audit.log("IMTS - Western Union", AuditEventType.COMPLETE, AuditEventStatus.SUCCESS,
                    Map.of("glId", glId, "date", reconDate, "module", moduleType.getModuleName()),
                    "Settlement completed by " + getCurrentUser() + " for " + reconDate);

            return "Western Union settlement completed for " + reconDate;

        } catch (Exception e) {
            log.error("[WU] Settlement FAILED for glId={}, date={}: {}", glId, reconDate, e.getMessage(), e);
            audit.log("IMTS - Western Union", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                    Map.of("glId", glId, "date", reconDate, "module", moduleType.getModuleName(),
                            "error", String.valueOf(e.getMessage())),
                    "Settlement FAILED for " + reconDate + ": " + e.getMessage());
            try {
                reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                        executionStartTime, Instant.now(), ModuleType.ProcessType.SETTLEMENT, ReconMgtStatus.FAILED, null);
            } catch (Exception statusEx) {
                log.error("[WU] Could not persist FAILED status for glId={}, date={}: {}",
                        glId, reconDate, statusEx.getMessage(), statusEx);
            }
            throw e;
        }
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
        GlMaintenance gl = glMaintenanceRepository.findById(glId).orElseThrow(() -> new IllegalArgumentException("GL Maintenance not found: " + glId));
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
    public void deleteDSSByModuleTypeAndSmntDate(ModuleType moduleType, java.util.Date settlementDate){
dailySettlementSummaryRepository.deleteAllByModuleTypeAndSettlementDate(moduleType,settlementDate);
    }
    private void saveMgDailySummary(List<MoneyGramTransactionRecord> activity,
                                    List<MoneyGamDailySummaryRecord> summary,
                                    Long glId, String reconDate, BigDecimal fxVariance, BigDecimal pendingVariance) {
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
            entity.setCommission(data.getCommission().add(fxVariance));  // adjusted by FX variance
            entity.setMktShare(null);           // not applicable for MG
            entity.setSendSett(data.getSendSett());
            entity.setLocTotal(data.getLocTotal());
            entity.setFxVariance(fxVariance);
            entity.setPendingVariance(pendingVariance);

            dailySettlementSummaryRepository.save(entity);
        } catch (Exception e) {
            log.error("[MG] Failed to save SettDailySummary for {}: {}", reconDate, e.getMessage(), e);
            throw new RuntimeException("Something went wrong while procesisng the settlement. please contact system admin for assistance");
        }
    }

    private void saveWuDailySummary(List<WesternUnionActivityRecord> activity, List<WesternUnionCommissionRecord> commission,
                                    List<WesternUnionSummaryRecord> summary, Long glId, String reconDate, BigDecimal fxVariance, BigDecimal pendingVariance) {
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
            entity.setMktShare(data.getMktShare() != null
                    ? data.getMktShare().add(fxVariance) : fxVariance);  // adjusted by FX variance
            entity.setSendSett(data.getSendSett());
            entity.setLocTotal(data.getLocTotal());
            entity.setFxVariance(fxVariance);
            entity.setPendingVariance(pendingVariance);

            dailySettlementSummaryRepository.save(entity);
        } catch (Exception e) {
            log.error("[WU] Failed to save SettDailySummary for {}: {}", reconDate, e.getMessage(), e);
            throw new RuntimeException("Something went wrong while procesisng the settlement. please contact system admin for assistance");
        }
    }
}
