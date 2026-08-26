package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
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
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class DataProcessor {

    private final RadixSort sorter;
    private final SerialTrackerRepository serialTrackerRepository;
    private final GlBalanceService glBalanceService;
    private final SerialService serialService;

    private static final String IPSL_SETTLEMENT_KEYWORD = "IPSL SETTLEMENT";
    private static final int MIN_SETTLEMENT_IN_WINDOW = 20;

    public List<Transactions> processPesalinkTransactions(List<Transactions> coreRecords, ModuleType moduleType, ModuleSession session, Date processingDate, List<GlMaintenance> gls, Set<String> carriedForwardTranIds) {

        if (coreRecords == null || coreRecords.isEmpty()) {
            return coreRecords == null ? new ArrayList<>() : coreRecords;
        }

        List<Transactions> newCoreRecords = prepareMutableSortedList(coreRecords);
        assignSequenceNumbers(newCoreRecords);

        log.info("sorted {} records for session {}", newCoreRecords.size(), session.getSessionName());

        Optional<SerialTracker> serialOpt = resolvePreviousSerial(moduleType, session, processingDate);
        if (serialOpt.isEmpty()) {
            throw new ResourceNotFoundException("SerialTracker not found for previous session. " +
                    "Ensure the previous session was fully reconciled.");
        }

        SerialTracker previousTracker = serialOpt.get();
        String anchorTranId = previousTracker.getBoundaryTranId();
        BigDecimal anchorBalance = previousTracker.getClosingRunningBalance();

        int anchorIndex = findAnchorByTranIdAndBalance(newCoreRecords, anchorTranId, anchorBalance);
        int sliceStart = anchorIndex + 1;


        List<Transactions> workingSlice;
        if (preTracking(session, previousTracker)) {
            List<Transactions> recovered = recoverTransactions(newCoreRecords, anchorIndex, carriedForwardTranIds);
            workingSlice = new ArrayList<>(recovered);
            if (sliceStart < newCoreRecords.size()) {
                workingSlice.addAll(newCoreRecords.subList(sliceStart, newCoreRecords.size()));
            }
        } else {
            if (sliceStart >= newCoreRecords.size()) {
                log.info("anchor [{}] is the last record in the file — zero new transactions for session [{}]",
                        anchorTranId, session.getSessionName());
                return new ArrayList<>();
            }
            workingSlice = newCoreRecords.subList(sliceStart, newCoreRecords.size());

        }

        log.info("working slice has {} records for session {}", workingSlice.size(), session.getSessionName());

        int upperBoundIndex = findLastSettlementBatchEnd(workingSlice, session);

        boolean useFallBack = false;

        if (upperBoundIndex < 0) {
            log.warn("No valid settlement batch end found for session {}. Returning full working slice.",
                    session.getSessionName());
            upperBoundIndex = workingSlice.size() - 1;
            useFallBack = true;
        }

        Transactions detectedBoundary = workingSlice.get(upperBoundIndex);

        Set<String> validTranIds = workingSlice.stream()
                .map(Transactions::getTranId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Transactions confirmedBoundary;
        if (useFallBack) {
            log.info("fallback boundary — skipping serialService.findBoundary(), using last transaction tranId=[{}]",
                    detectedBoundary.getTranId());
            confirmedBoundary = detectedBoundary;
        } else {
            confirmedBoundary = serialService.findBoundary(
                    workingSlice, detectedBoundary, processingDate, session, moduleType.getId(), validTranIds);

            if (confirmedBoundary == null) {
                return new ArrayList<>(workingSlice);
            }
        }

        final Transactions finalBoundary = resolveFullBoundaryRecord(confirmedBoundary, workingSlice);
        if (finalBoundary.getTranId().equals(anchorTranId)) {
            log.info("finalBoundary [{}] equals anchor — zero new transactions for session [{}]",
                    anchorTranId, session.getSessionName());
            return new ArrayList<>();
        }

        boolean finalUseFallBack = useFallBack;
        boolean finalUseFallBack1 = useFallBack;
        serialTrackerRepository
                .findByModuleTypeAndSessionOrderAndReconDate(
                        moduleType, session.getSessionOrder(), processingDate)
                .ifPresentOrElse(
                        existing -> {
                            existing.setBoundaryTranId(finalBoundary.getTranId());
                            existing.setTracer(finalUseFallBack ? SerialTracker.Tracer.FALLBACK : SerialTracker.Tracer.SETTLEMENT);
                            existing.setClosingRunningBalance(
                                    finalBoundary.getRunningBalance() == null ? null :
                                            finalBoundary.getRunningBalance().setScale(2, RoundingMode.HALF_UP));
                            serialTrackerRepository.save(existing);
                            log.info("updated SerialTracker — tranId=[{}] balance=[{}] session=[{}]",
                                    finalBoundary.getTranId(), finalBoundary.getRunningBalance(), session.getSessionName());
                        },
                        () -> {
                            serialTrackerRepository.save(
                                    SerialTracker.builder()
                                            .moduleType(moduleType)
                                            .session(session)
                                            .reconDate(processingDate)
                                            .boundaryTranId(finalBoundary.getTranId())
                                            .tracer(finalUseFallBack1 ? SerialTracker.Tracer.FALLBACK : SerialTracker.Tracer.SETTLEMENT)
                                            .closingRunningBalance(
                                                    finalBoundary.getRunningBalance() == null ? null :
                                                            finalBoundary.getRunningBalance().setScale(2, RoundingMode.HALF_UP))
                                            .build());
                            log.info("created SerialTracker — tranId=[{}] balance=[{}] session=[{}]",
                                    finalBoundary.getTranId(), finalBoundary.getRunningBalance(), session.getSessionName());
                        });

        int boundaryIndexInSlice = -1;
        for (int i = 0; i < workingSlice.size(); i++) {
            if (finalBoundary.getTranId().equals(workingSlice.get(i).getTranId())) {
                boundaryIndexInSlice = i;
                break;
            }
        }

        List<Transactions> finalSlice = (boundaryIndexInSlice >= 0)
                ? new ArrayList<>(workingSlice.subList(0, boundaryIndexInSlice + 1))
                : new ArrayList<>(workingSlice);

        log.info("final slice has {} new records for session=[{}] (boundary included).",
                finalSlice.size(), session.getSessionName());

        if (!finalSlice.isEmpty() && !gls.isEmpty()) {
            final GlMaintenance gl = gls.getFirst();
            final Transactions first = finalSlice.getFirst();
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
                    log.info("saved opening balance=[{}] for session=[{}]",
                            openingBal, session.getSessionName());
                } catch (Exception e) {
                    log.error("Failed to save opening balance for session=[{}]", session.getSessionName(), e);
                }
            }

            if (finalBoundary.getRunningBalance() != null) {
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
                    log.info("saved closing balance=[{}] for session=[{}]",
                            finalBoundary.getRunningBalance(), session.getSessionName());
                } catch (Exception e) {
                    log.error("Failed to save closing balance for session=[{}]", session.getSessionName(), e);
                }
            }
        }

        return finalSlice;
    }

    private boolean preTracking(ModuleSession session, SerialTracker previousTracker) {
        return session.getSessionOrder() == 1 && previousTracker.getTracer() == SerialTracker.Tracer.FALLBACK;
    }

    private List<Transactions> recoverTransactions(List<Transactions> sortedRecords, int anchorIndex, Set<String> carriedForwardTranIds) {
        if (carriedForwardTranIds == null || carriedForwardTranIds.isEmpty()) {
            return List.of();
        }

        return sortedRecords.subList(0, anchorIndex + 1).stream()
                .filter(t -> t.getTranId() != null && !carriedForwardTranIds.contains(t.getTranId()))
                .toList();
    }


    private int findLastSettlementBatchEnd(List<Transactions> slice, ModuleSession session) {
        if (slice.size() < 2) return -1;


        for (int i = slice.size() - 2; i >= 0; i--) {
            Transactions current = slice.get(i);
            Transactions nextRow = slice.get(i + 1);

            if (current.getColumnR() != null) continue;
            if (nextRow.getColumnR() == null) continue;

            if (!isTimestampInSessionWindow(nextRow.getColumnR(), session)) continue;

            int ipslCount = countIpslSettlementInWindow(slice, i, 100);
            if (ipslCount < MIN_SETTLEMENT_IN_WINDOW) continue;

            log.info("SUCCESS: Settlement batch end for session [{}] at index {} | tranId={} | next DT={} | IPSL={}/100",
                    session.getSessionName(), i, current.getTranId(), nextRow.getColumnR(), ipslCount);

            return i;
        }

        log.warn("No valid settlement batch end found for session [{}]", session.getSessionName());
        return -1;
    }

    private boolean isTimestampInSessionWindow(LocalDateTime timestamp, ModuleSession session) {
        if (timestamp == null) return false;

        int hour = timestamp.getHour();
        int minute = timestamp.getMinute();

        if (session.getSessionOrder() == 1) {
            return (hour == 8 && minute >= 30) || (hour > 8 && hour < 14) || (hour == 14 && minute == 0);
        } else if (session.getSessionOrder() == 2) {
            return (hour == 14 && minute >= 30) || (hour > 14 && hour < 18) || (hour == 18 && minute == 0);
        }

        return false;
    }

    private int countIpslSettlementInWindow(List<Transactions> slice, int endIndex, int windowSize) {
        int count = 0;
        int start = Math.max(0, endIndex - windowSize + 1);

        for (int j = start; j <= endIndex; j++) {
            String particular = slice.get(j).getTranParticular();
            if (particular != null && particular.contains(IPSL_SETTLEMENT_KEYWORD)) {
                count++;
            }
        }
        return count;
    }


    private List<Transactions> prepareMutableSortedList(List<Transactions> coreRecords) {
        List<Transactions> newCoreRecords;
        try {
            newCoreRecords = coreRecords;
            if (coreRecords.size() >= 2) {
                sorter.sort(newCoreRecords);
            }
        } catch (UnsupportedOperationException e) {
            log.info("coreRecords list is immutable, creating a mutable copy");
            newCoreRecords = new ArrayList<>(coreRecords);
            if (newCoreRecords.size() >= 2) {
                sorter.sort(newCoreRecords);
            }
        }
        return newCoreRecords;
    }

    private void assignSequenceNumbers(List<Transactions> sorted) {
        for (int i = 0; i < sorted.size(); i++) {
            sorted.get(i).setSequenceNumber(i + 1);
        }
    }

    private Transactions resolveFullBoundaryRecord(Transactions confirmedBoundary, List<Transactions> workingSlice) {
        if (confirmedBoundary.getSequenceNumber() != null) {
            return confirmedBoundary;
        }

        BigDecimal rb = confirmedBoundary.getRunningBalance();
        BigDecimal rb2 = rb == null ? null : rb.setScale(2, RoundingMode.HALF_UP);

        for (Transactions t : workingSlice) {
            if (confirmedBoundary.getTranId().equals(t.getTranId())) {
                if (rb2 != null && t.getRunningBalance() != null) {
                    if (rb2.compareTo(t.getRunningBalance().setScale(2, RoundingMode.HALF_UP)) == 0) {
                        return t;
                    }
                }
            }
        }
        return workingSlice.stream()
                .filter(t -> confirmedBoundary.getTranId().equals(t.getTranId()))
                .findFirst()
                .orElse(confirmedBoundary);
    }

    private Optional<SerialTracker> resolvePreviousSerial(ModuleType moduleType, ModuleSession session, Date reconDate) {
        int currentSessionOrder = session.getSessionOrder();
        if (currentSessionOrder > 1) {
            return serialTrackerRepository.findByModuleTypeAndSessionOrderAndReconDate(
                    moduleType, currentSessionOrder - 1, reconDate);
        } else {
            return serialTrackerRepository.findPreviousDateLastBoundary(moduleType, reconDate);
        }
    }

    private int findAnchorByTranIdAndBalance(List<Transactions> records, String anchorTranId, BigDecimal anchorBalance) {
        BigDecimal anchor2dp = anchorBalance == null ? null : anchorBalance.setScale(2, RoundingMode.HALF_UP);

        for (int i = 0; i < records.size(); i++) {
            Transactions t = records.get(i);
            if (anchorTranId.equals(t.getTranId())) {
                BigDecimal fileBal = t.getRunningBalance();
                if (anchor2dp != null && fileBal != null &&
                        anchor2dp.compareTo(fileBal.setScale(2, RoundingMode.HALF_UP)) == 0) {
                    return i;
                }
            }
        }

        for (int i = 0; i < records.size(); i++) {
            if (anchorTranId.equals(records.get(i).getTranId())) {
                return i;
            }
        }

        throw new ResourceNotFoundException("Anchor record not found — tranId=[" + anchorTranId + "]");
    }
}