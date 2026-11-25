package co.ke.emtechhousee.emtr.ReconEngine.services.variancelogic;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.UnmatchedTotals;
import co.ke.emtechhousee.emtr.ReconEngine.models.MatchesVarianceTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.OutstandingVarianceTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.OutstandingVarianceTrackerRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.MatchVarianceTrackerRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Service
@RequiredArgsConstructor
@Slf4j
public class VarianceTracking {

    private final MatchVarianceTrackerRepository matchVarianceTrackerRepository;
    private final OutstandingVarianceTrackerRepository outstandingVarianceTrackerRepository;
    private final VarianceEmailNotifier varianceEmailNotifier;

    private static final ThreadLocal<ConcurrentHashMap<Long, GlVarianceAccumulator>> matchedVarianceAccumulators = ThreadLocal.withInitial(ConcurrentHashMap::new);

    private static final ThreadLocal<ConcurrentHashMap<Long, UnmatchedVarianceAccumulator>> unmatchedVarianceAccumulators = ThreadLocal.withInitial(ConcurrentHashMap::new);

    @Data
    private static class GlVarianceAccumulator {
        private final AtomicReference<BigDecimal> totalCredits = new AtomicReference<>(BigDecimal.ZERO);
        private final AtomicReference<BigDecimal> totalDebits = new AtomicReference<>(BigDecimal.ZERO);

        public void addTransaction(String tranType, BigDecimal amount) {
            if (amount == null) return;
            if ("C".equalsIgnoreCase(tranType)) {
                totalCredits.accumulateAndGet(amount, BigDecimal::add);
            } else if ("D".equalsIgnoreCase(tranType)) {
                totalDebits.accumulateAndGet(amount, BigDecimal::add);
            }
        }

        public BigDecimal calculateVariance() {
            return totalCredits.get().subtract(totalDebits.get());
        }

        public void reset() {
            totalCredits.set(BigDecimal.ZERO);
            totalDebits.set(BigDecimal.ZERO);
        }
    }

    @Data
    private static class UnmatchedVarianceAccumulator {
        private final AtomicReference<BigDecimal> sourceCredits = new AtomicReference<>(BigDecimal.ZERO);
        private final AtomicReference<BigDecimal> sourceDebits  = new AtomicReference<>(BigDecimal.ZERO);
        private final AtomicReference<BigDecimal> destCredits   = new AtomicReference<>(BigDecimal.ZERO);
        private final AtomicReference<BigDecimal> destDebits    = new AtomicReference<>(BigDecimal.ZERO);

        public void record(SourceType source, String tranType, BigDecimal amount) {
            if (amount == null || tranType == null) return;
            boolean isCredit = "C".equalsIgnoreCase(tranType);
            boolean isSource = SourceType.SOURCE.equals(source);

            if (isSource && isCredit)  sourceCredits.accumulateAndGet(amount, BigDecimal::add);
            else if (isSource)         sourceDebits.accumulateAndGet(amount, BigDecimal::add);
            else if (isCredit)         destCredits.accumulateAndGet(amount, BigDecimal::add);
            else                       destDebits.accumulateAndGet(amount, BigDecimal::add);
        }

        public void reset() {
            sourceCredits.set(BigDecimal.ZERO);
            sourceDebits.set(BigDecimal.ZERO);
            destCredits.set(BigDecimal.ZERO);
            destDebits.set(BigDecimal.ZERO);
        }
    }

    public void trackPerGl(GlMaintenance glMaintenance) {
        matchedVarianceAccumulators.get().computeIfAbsent(glMaintenance.getId(), k -> new GlVarianceAccumulator());
        unmatchedVarianceAccumulators.get().computeIfAbsent(glMaintenance.getId(), k -> new UnmatchedVarianceAccumulator());
        log.debug("Tracking variance for GL: {}", glMaintenance.getGlName());
    }

    public void recordMatchedTxn(GlMaintenance glMaintenance, String tranType, BigDecimal amount) {
        GlVarianceAccumulator accumulator = matchedVarianceAccumulators.get().get(glMaintenance.getId());
        if (accumulator != null && amount != null) {
            accumulator.addTransaction(tranType, amount);
        }
    }

    public void recordUnmatchedTxn(GlMaintenance gl, SourceType source, String tranType, BigDecimal amount) {
        if (gl == null) return;
        UnmatchedVarianceAccumulator acc = unmatchedVarianceAccumulators.get().get(gl.getId());
        if (acc != null) {
            acc.record(source, tranType, amount);
        }
    }

    public Map<Long, UnmatchedTotals> getUnmatchedTotalsPerGl() {
        Map<Long, UnmatchedTotals> result = new HashMap<>();
        unmatchedVarianceAccumulators.get().forEach((glId, acc) ->
                result.put(glId, new UnmatchedTotals(
                        acc.getSourceCredits().get(),
                        acc.getSourceDebits().get(),
                        acc.getDestCredits().get(),
                        acc.getDestDebits().get()
                ))
        );
        return result;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persistAllVariances(List<GlMaintenance> gls, Date reconDate) {
        ConcurrentHashMap<Long, GlVarianceAccumulator> accumulators = matchedVarianceAccumulators.get();
        List<MatchesVarianceTracker> trackers = new ArrayList<>();

        for (GlMaintenance gl : gls) {
            GlVarianceAccumulator accumulator = accumulators.get(gl.getId());
            if (accumulator != null) {
                BigDecimal variance = accumulator.calculateVariance();
                trackers.add(MatchesVarianceTracker.builder()
                        .glMaintenance(gl)
                        .reconDate(reconDate)
                        .totalCredits(accumulator.getTotalCredits().get())
                        .totalDebits(accumulator.getTotalDebits().get())
                        .variance(variance)
                        .build());
                accumulator.reset();
            }
        }

        if (!trackers.isEmpty()) {
            matchVarianceTrackerRepository.deleteByGlMaintenanceInAndReconDate(gls, reconDate);
            matchVarianceTrackerRepository.saveAll(trackers);
            log.info("Persisted matched variances for {} GLs", trackers.size());
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persistAutoBalanceVariances(Date reconDate, Map<String, Map<String, Transactions>> coreRrnGroups, Map<String, Map<String, Transactions>> thirdPartyRrnGroups) {

        record TrackerKey(Long glId, String branch, String currency) {}

        Map<TrackerKey, OutstandingVarianceTracker> trackerMap = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, Transactions>> coreEntry : coreRrnGroups.entrySet()) {
            String groupKey = coreEntry.getKey();
            Map<String, Transactions> coreDupKeyMap = coreEntry.getValue();
            if (coreDupKeyMap == null || coreDupKeyMap.isEmpty()) continue;

            Map<String, Transactions> tpDupKeyMap = thirdPartyRrnGroups.get(groupKey);
            if (tpDupKeyMap == null || tpDupKeyMap.isEmpty()) continue;

            Transactions firstCore = coreDupKeyMap.values().iterator().next();
            Transactions tpEntry = tpDupKeyMap.values().iterator().next();

            BigDecimal rawCoreClosing = firstCore.getClosingBalance();
            BigDecimal rawTpClosing = tpEntry.getClosingBalance();
            if (rawCoreClosing == null || rawTpClosing == null) {
                log.warn("AutoBalanceVariance: skipping group={} — missing closing balance. core={} tp={}",
                        groupKey, rawCoreClosing, rawTpClosing);
                continue;
            }

            GlMaintenance gl = firstCore.getGlMaintenance();
            String branch = firstCore.getBranch();
            String currency = firstCore.getTransactionCurrency();
            TrackerKey key = new TrackerKey(gl.getId(), branch, currency);

            if (trackerMap.containsKey(key)) {
                OutstandingVarianceTracker existing = trackerMap.get(key);
                BigDecimal existingCoreClosing = existing.getSourceClosingBalance();
                if (existingCoreClosing.compareTo(rawCoreClosing.abs()) != 0) {
                    log.warn("AutoBalanceVariance: conflicting closing balances for gl={} branch={} currency={} — existing={} new={}",
                            gl.getId(), branch, currency, existingCoreClosing, rawCoreClosing.abs());
                }
                continue;
            }

            BigDecimal coreClosing = rawCoreClosing.abs();
            BigDecimal tpClosing = rawTpClosing.abs();
            BigDecimal netVariance = coreClosing.subtract(tpClosing);

            trackerMap.put(key, OutstandingVarianceTracker.builder()
                    .glMaintenance(gl)
                    .branch(branch)
                    .currency(currency)
                    .reconDate(reconDate)
                    .sourceClosingBalance(coreClosing)
                    .destinationClosingBalance(tpClosing)
                    .netVariance(netVariance)
                    .build());
        }

        List<OutstandingVarianceTracker> savedTrackers = new ArrayList<>();
        for (OutstandingVarianceTracker tracker : trackerMap.values()) {
            outstandingVarianceTrackerRepository.deleteByReconDateAndGlMaintenanceAndBranchAndCurrency(tracker.getReconDate(), tracker.getGlMaintenance(), tracker.getBranch(), tracker.getCurrency());
            outstandingVarianceTrackerRepository.flush();
            OutstandingVarianceTracker saved = outstandingVarianceTrackerRepository.save(tracker);
            if (saved.getNetVariance() != null && saved.getNetVariance().compareTo(BigDecimal.ZERO) != 0) {
                BigDecimal tolerance = BigDecimal.ZERO;
                if (saved.getGlMaintenance() != null && saved.getGlMaintenance().getTolerance() != null
                        && saved.getGlMaintenance().getTolerance().compareTo(BigDecimal.ZERO) > 0) {
                    tolerance = saved.getGlMaintenance().getTolerance();
                }
                if (saved.getNetVariance().abs().compareTo(tolerance) > 0) {
                    savedTrackers.add(saved);
                }
            }
        }

        if (!savedTrackers.isEmpty()) {
            varianceEmailNotifier.sendVarianceAlerts(savedTrackers);
        }
    }


    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persistUnmatchedVariances(List<GlMaintenance> gls, Date reconDate, Map<Long, BigDecimal> sourceClosingByGl, Map<Long, BigDecimal> destClosingByGl, Map<Long, BigDecimal> netVarianceByGl) {

        ConcurrentHashMap<Long, UnmatchedVarianceAccumulator> accumulators = unmatchedVarianceAccumulators.get();
        List<OutstandingVarianceTracker> trackers = new ArrayList<>();

        for (GlMaintenance gl : gls) {
            UnmatchedVarianceAccumulator acc = accumulators.get(gl.getId());
            if (acc == null) continue;

            BigDecimal sourceClosing = sourceClosingByGl.getOrDefault(gl.getId(), BigDecimal.ZERO);
            BigDecimal destClosing   = destClosingByGl.getOrDefault(gl.getId(), BigDecimal.ZERO);
            BigDecimal netVariance   = netVarianceByGl.getOrDefault(gl.getId(), BigDecimal.ZERO);

            trackers.add(OutstandingVarianceTracker.builder()
                    .glMaintenance(gl)
                    .reconDate(reconDate)
                    .totalSourceCredits(acc.getSourceCredits().get())
                    .totalSourceDebits(acc.getSourceDebits().get())
                    .totalDestinationCredits(acc.getDestCredits().get())
                    .totalDestinationDebits(acc.getDestDebits().get())
                    .sourceClosingBalance(sourceClosing)
                    .destinationClosingBalance(destClosing)
                    .netVariance(netVariance)
                    .build());

            acc.reset();
        }

        if (!trackers.isEmpty()) {
            outstandingVarianceTrackerRepository.deleteByReconDateAndGlMaintenanceIn(reconDate, gls);
            outstandingVarianceTrackerRepository.saveAll(trackers);
            log.info("Persisted recon variances for {} GLs", trackers.size());
        }
    }

    public void cleanUp() {
        ConcurrentHashMap<Long, GlVarianceAccumulator> accumulators = matchedVarianceAccumulators.get();
        if (accumulators != null) accumulators.clear();
        matchedVarianceAccumulators.remove();

        ConcurrentHashMap<Long, UnmatchedVarianceAccumulator> unmatched = unmatchedVarianceAccumulators.get();
        if (unmatched != null) unmatched.clear();
        unmatchedVarianceAccumulators.remove();
    }
    public void deleteVarTrackByGlMaintenceAndReconDate(GlMaintenance glMaintenance, Date reconDate){
        log.warn("Deleting variance trackers for GL {} from reconDate {} onward", glMaintenance.getId(), reconDate);
        matchVarianceTrackerRepository.deleteAllByGlMaintenanceAndReconDateGreaterThanEqual(glMaintenance, reconDate);
        outstandingVarianceTrackerRepository.deleteAllByGlMaintenanceAndReconDateGreaterThanEqual(glMaintenance, reconDate);
    }
}
