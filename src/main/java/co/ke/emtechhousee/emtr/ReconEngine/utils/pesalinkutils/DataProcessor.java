package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.utils.RadixSort;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.models.SerialTracker;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.repositories.SerialTrackerRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Service.GlBalanceService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class DataProcessor {

    private final RadixSort sorter;
    private final SerialTrackerRepository serialTrackerRepository;
    private final GlBalanceService glBalanceService;
    private final SerialService serialService;

    public List<Transactions> processPesalinkTransactions(List<Transactions> coreRecords, ModuleType moduleType,ModuleSession session, Date processingDate, List<GlMaintenance> gls) {

        if (coreRecords == null || coreRecords.isEmpty()) {
            return coreRecords == null ? new ArrayList<>() : coreRecords;
        }

        List<Transactions> newCoreRecords;
        try {
            newCoreRecords = coreRecords;
            if (coreRecords.size() >= 2) {
                sorter.sort(newCoreRecords);
            }
        } catch (UnsupportedOperationException e) {
            log.info("Pesalink: coreRecords list is immutable, creating a mutable copy");
            newCoreRecords = new ArrayList<>(coreRecords);
            if (newCoreRecords.size() >= 2) {
                sorter.sort(newCoreRecords);
            }
        }

        assignSequenceNumbers(newCoreRecords);
        log.info("Pesalink: sorted {} new core records by serialNumber", newCoreRecords.size());

        // Debug logging for specific RRN
        newCoreRecords.stream()
                .filter(t -> "260324723940".equals(t.getRrn()))
                .forEach(t -> log.info("[DEBUG_RRN] Found in newCoreRecords: rrn={}, tranId={}, balance={}, particulars={}",
                        t.getRrn(), t.getTranId(), t.getRunningBalance(), t.getTranParticular()));

        Optional<SerialTracker> serialOpt = resolvePreviousSerial(
                moduleType, session, processingDate);

        if (serialOpt.isEmpty()) {
            throw new ResourceNotFoundException(
                    "SerialTracker not found for previous session. " +
                            "Ensure the previous session was fully reconciled.");
        }

        SerialTracker previousTracker = serialOpt.get();
        String anchorTranId      = previousTracker.getBoundaryTranId();
        BigDecimal anchorBalance = previousTracker.getClosingRunningBalance();

        int anchorIndex = findAnchorByTranIdAndBalance(
                newCoreRecords, anchorTranId, anchorBalance);

        int sliceStart = anchorIndex + 1;
        if (sliceStart >= newCoreRecords.size()) {
            throw new RuntimeException(
                    "Anchor record [" + anchorTranId + "] is the last record in the file. " +
                            "Verify the correct file was uploaded for this session and date.");
        }

        List<Transactions> workingSlice = newCoreRecords.subList(sliceStart, newCoreRecords.size());

        log.info("Pesalink: working slice has {} records (anchor excluded, " +
                        "from index={} to end of file).",
                workingSlice.size(), sliceStart);

        // Debug logging for specific RRN in workingSlice
        workingSlice.stream()
                .filter(t -> "260324723940".equals(t.getRrn()))
                .forEach(t -> log.info("[DEBUG_RRN] Found in workingSlice: rrn={}, tranId={}, balance={}, particulars={}",
                        t.getRrn(), t.getTranId(), t.getRunningBalance(), t.getTranParticular()));

        int upperBoundIndex = findUpperBound(workingSlice);

        if (upperBoundIndex < 0) {

            return new ArrayList<>(workingSlice);
        }

        Transactions detectedBoundary = workingSlice.get(upperBoundIndex);


        Set<String> validTranIds = workingSlice.stream()
                .map(Transactions::getTranId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Transactions confirmedBoundary = serialService.findBoundary(workingSlice, detectedBoundary, processingDate, session, moduleType.getId(), validTranIds);

        if (confirmedBoundary == null) {
            return new ArrayList<>(workingSlice);
        }

        final Transactions finalBoundary = resolveFullBoundaryRecord(
                confirmedBoundary, workingSlice);

        serialTrackerRepository
                .findByModuleTypeAndSessionOrderAndReconDate(
                        moduleType, session.getSessionOrder(), processingDate)
                .ifPresentOrElse(
                        existing -> {
                            existing.setBoundaryTranId(finalBoundary.getTranId());
                            existing.setClosingRunningBalance(
                                    finalBoundary.getRunningBalance() == null ? null : finalBoundary.getRunningBalance().setScale(2, java.math.RoundingMode.HALF_UP));
                            serialTrackerRepository.save(existing);
                            log.info("Pesalink: updated SerialTracker — tranId=[{}] " +
                                            "balance=[{}] session=[{}]",
                                    finalBoundary.getTranId(),
                                    finalBoundary.getRunningBalance(),
                                    session.getSessionName());
                        },
                        () -> {
                            serialTrackerRepository.save(
                                    SerialTracker.builder()
                                            .moduleType(moduleType)
                                            .session(session)
                                            .reconDate(processingDate)
                                            .boundaryTranId(finalBoundary.getTranId())
                                            .closingRunningBalance(
                                                    finalBoundary.getRunningBalance() == null ? null : finalBoundary.getRunningBalance().setScale(2, java.math.RoundingMode.HALF_UP))
                                            .build());
                            log.info("Pesalink: created SerialTracker — tranId=[{}] " +
                                            "balance=[{}] session=[{}]",
                                    finalBoundary.getTranId(),
                                    finalBoundary.getRunningBalance(),
                                    session.getSessionName());
                        });

        if (finalBoundary.getRunningBalance() != null && !gls.isEmpty()) {
            GlMaintenance gl = gls.getFirst();
            try {
                GLBalance closingBal = GLBalance.builder()
                        .glAccount(gl.getGlNumber())
                        .glMaintenance(gl)
                        .moduleType(moduleType)
                        .session(session)
                        .reconDate(processingDate)
                        .sourceType(SourceType.SOURCE)
                        .closingBalance(finalBoundary.getRunningBalance().doubleValue())
                        .build();
                glBalanceService.saveGlBalances(List.of(closingBal));
                log.info("Pesalink: saved closing balance=[{}] for session=[{}].",
                        finalBoundary.getRunningBalance(), session.getSessionName());
            } catch (Exception e) {
                log.error("Pesalink: failed to save closing balance for session=[{}] — {}",
                        session.getSessionName(), e.getMessage(), e);
            }
        }

        int boundaryIndexInSlice = -1;
        for (int i = 0; i < workingSlice.size(); i++) {
            if (finalBoundary.getTranId().equals(workingSlice.get(i).getTranId())) {
                boundaryIndexInSlice = i;
                break;
            }
        }

        List<Transactions> finalSlice;
        if (boundaryIndexInSlice >= 0) {
            finalSlice = new ArrayList<>(
                    workingSlice.subList(0, boundaryIndexInSlice + 1));
        } else {
            log.warn("Pesalink: confirmed boundary tranId=[{}] not found in working " +
                            "slice — returning full working slice.",
                    finalBoundary.getTranId());
            finalSlice = new ArrayList<>(workingSlice);
        }

        log.info("Pesalink: final slice has {} new records for session=[{}] " +
                        "(anchor excluded, boundary included).",
                finalSlice.size(), session.getSessionName());

        if (!finalSlice.isEmpty() && !gls.isEmpty()) {
            final GlMaintenance gl     = gls.getFirst();
            final Transactions first   = finalSlice.getFirst();
            final BigDecimal openingBal = first.getRunningBalance();

            if (openingBal != null) {
                try {
                    GLBalance openingBalance = GLBalance.builder()
                            .glAccount(gl.getGlNumber())
                            .glMaintenance(gl)
                            .moduleType(moduleType)
                            .session(session)
                            .reconDate(processingDate)
                            .sourceType(SourceType.SOURCE)
                            .openingBalance(openingBal.doubleValue())
                            .build();
                    glBalanceService.saveGlBalances(List.of(openingBalance));
                    log.info("Pesalink: saved opening balance=[{}] for session=[{}] " +
                                    "from first record tranId=[{}].",
                            openingBal, session.getSessionName(), first.getTranId());
                } catch (Exception e) {
                    log.error("Pesalink: failed to save opening balance for " +
                                    "session=[{}] — {}", session.getSessionName(),
                            e.getMessage(), e);
                }
            } else {
                log.warn("Pesalink: first record tranId=[{}] has null runningBalance. " +
                                "Opening balance NOT saved for session=[{}].",
                        first.getTranId(), session.getSessionName());
            }
        }

        return finalSlice;
    }


    private void assignSequenceNumbers(List<Transactions> sorted) {
        for (int i = 0; i < sorted.size(); i++) {
            sorted.get(i).setSequenceNumber(i + 1);
        }
    }


    private int findUpperBound(List<Transactions> slice) {
        for (int i = slice.size() - 1; i >= 0; i--) {
            Transactions t = slice.get(i);
            if (t.getTranParticular() != null && t.getTranParticular().contains("14% VAT")) {
                return i;
            }
        }
        return -1;
    }


    private Transactions resolveFullBoundaryRecord(
            Transactions confirmedBoundary, List<Transactions> workingSlice) {

        if (confirmedBoundary.getSequenceNumber() != null) {
            return confirmedBoundary;
        }

        java.math.BigDecimal rb = confirmedBoundary.getRunningBalance();
        java.math.BigDecimal rb2 = rb == null ? null : rb.setScale(2, java.math.RoundingMode.HALF_UP);

        // Try strict: tranId + 2dp runningBalance
        for (Transactions t : workingSlice) {
            if (confirmedBoundary.getTranId().equals(t.getTranId())) {
                if (rb2 != null && t.getRunningBalance() != null) {
                    if (rb2.compareTo(t.getRunningBalance().setScale(2, java.math.RoundingMode.HALF_UP)) == 0) {
                        return t;
                    }
                }
            }
        }
        // Fallback: tranId only
        return workingSlice.stream()
                .filter(t -> confirmedBoundary.getTranId().equals(t.getTranId()))
                .findFirst()
                .orElse(confirmedBoundary);
    }

    private Optional<SerialTracker> resolvePreviousSerial(
            ModuleType moduleType, ModuleSession session, Date reconDate) {

        int currentSessionOrder = session.getSessionOrder();

        if (currentSessionOrder > 1) {
            Optional<SerialTracker> sameDatePrevious =
                    serialTrackerRepository.findByModuleTypeAndSessionOrderAndReconDate(
                            moduleType, currentSessionOrder - 1, reconDate);
            if (sameDatePrevious.isEmpty()) {
                throw new ResourceNotFoundException(
                        "SerialTracker not found for session order [" +
                                (currentSessionOrder - 1) + "] on date [" + reconDate + "]. " +
                                "Ensure the previous session completed successfully.");
            }
            return sameDatePrevious;
        } else {
            return serialTrackerRepository.findPreviousDateLastBoundary(
                    moduleType, reconDate);
        }
    }

    private int findAnchorByTranIdAndBalance(
            List<Transactions> records,
            String anchorTranId,
            BigDecimal anchorBalance) {

        BigDecimal anchor2dp = anchorBalance == null ? null : anchorBalance.setScale(2, java.math.RoundingMode.HALF_UP);

        for (int i = 0; i < records.size(); i++) {
            Transactions t = records.get(i);
            boolean tranIdMatches  = anchorTranId.equals(t.getTranId());
            BigDecimal fileBal = t.getRunningBalance();
            boolean balanceMatches = anchor2dp != null
                    && fileBal != null
                    && anchor2dp.compareTo(fileBal.setScale(2, java.math.RoundingMode.HALF_UP)) == 0;
            if (tranIdMatches && balanceMatches) {
                log.info("Pesalink: anchor matched by tranId+2dp-balance at index=[{}].", i);
                return i;
            }
        }

        log.warn("Pesalink: no record matched tranId=[{}] AND 2dp balance=[{}]. " +
                "Falling back to tranId-only match.", anchorTranId, anchor2dp);
        for (int i = 0; i < records.size(); i++) {
            if (anchorTranId.equals(records.get(i).getTranId())) {
                log.warn("Pesalink: tranId-only match at index=[{}]. " +
                                "File balance=[{}] vs expected(2dp)=[{}].",
                        i, records.get(i).getRunningBalance(), anchor2dp);
                return i;
            }
        }

        throw new ResourceNotFoundException(
                "Anchor record not found — tranId=[" + anchorTranId + "] " +
                        "2dp-balance=[" + anchor2dp + "] not in sorted records. " +
                        "File may be incorrect or belong to a different date.");
    }
}