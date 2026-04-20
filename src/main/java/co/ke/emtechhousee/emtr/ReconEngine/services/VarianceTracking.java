package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.UnmatchedTotals;
import co.ke.emtechhousee.emtr.ReconEngine.models.MatchesVarianceTracker;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.VarianceTrackerRepository;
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

    private final VarianceTrackerRepository varianceTrackerRepository;

    private static final ThreadLocal<ConcurrentHashMap<Long, GlVarianceAccumulator>> varianceAccumulators =
            ThreadLocal.withInitial(ConcurrentHashMap::new);

    @Data
    private static class GlVarianceAccumulator {
        private final AtomicReference<BigDecimal> totalCredits = new AtomicReference<>(BigDecimal.ZERO);
        private final AtomicReference<BigDecimal> totalDebits = new AtomicReference<>(BigDecimal.ZERO);

        public void addTransaction(String tranType, BigDecimal amount) {
            if (amount == null) return;
//            BigDecimal absoluteAmount = amount.abs();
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

    public void trackPerGl(GlMaintenance glMaintenance) {
        ConcurrentHashMap<Long, GlVarianceAccumulator> accumulators = varianceAccumulators.get();
        accumulators.computeIfAbsent(glMaintenance.getId(), k -> new GlVarianceAccumulator());
        log.debug("Tracking variance for GL: {}", glMaintenance.getGlName());
    }

    public void recordMatchedTxn(GlMaintenance glMaintenance, String tranType, BigDecimal amount) {
        ConcurrentHashMap<Long, GlVarianceAccumulator> accumulators = varianceAccumulators.get();
        GlVarianceAccumulator accumulator = accumulators.get(glMaintenance.getId());
        if (accumulator != null && amount != null) {
            accumulator.addTransaction(tranType, amount);
        }
    }

    public void recordUnmatchedTxn(SourceType sourceType, String tranType, BigDecimal amount) {
        UnmatchedVarianceAccumulator accumulator = unmatchedAccumulator.get();
        accumulator.record(sourceType, tranType, amount);
    }

    public UnmatchedTotals getUnmatchedTotals() {
        UnmatchedVarianceAccumulator accumulator = unmatchedAccumulator.get();
        return new UnmatchedTotals(
                accumulator.sourceCredits.get(),
                accumulator.sourceDebits.get(),
                accumulator.destinationCredits.get(),
                accumulator.destinationDebits.get()

        );

    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persistAllVariances(List<GlMaintenance> gls, Date reconDate) {
        ConcurrentHashMap<Long, GlVarianceAccumulator> accumulators = varianceAccumulators.get();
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
            varianceTrackerRepository.deleteByGlMaintenanceInAndReconDate(gls, reconDate);
            varianceTrackerRepository.saveAll(trackers);
            log.info("Persisted variances for {} GLs", trackers.size());
        }
    }

    public void cleanUp() {
        ConcurrentHashMap<Long, GlVarianceAccumulator> accumulators = varianceAccumulators.get();
        if (accumulators != null) {
            accumulators.clear();
        }
        varianceAccumulators.remove();
        unmatchedAccumulator.remove();
    }

    private static  class UnmatchedVarianceAccumulator {
        private final AtomicReference<BigDecimal> sourceCredits = new AtomicReference<>(BigDecimal.ZERO);
        private final AtomicReference<BigDecimal> sourceDebits = new AtomicReference<>(BigDecimal.ZERO);
        private final AtomicReference<BigDecimal> destinationCredits = new AtomicReference<>(BigDecimal.ZERO);
        private final AtomicReference<BigDecimal> destinationDebits = new AtomicReference<>(BigDecimal.ZERO);

        public void record(SourceType sourceType, String tranType, BigDecimal amount) {
            if (amount == null || tranType == null) return;
            boolean isCredit = "C".equalsIgnoreCase(tranType);
            boolean isSource = SourceType.SOURCE == sourceType;

            if (isSource && isCredit) sourceCredits.accumulateAndGet(amount, BigDecimal::add);
            else if (isSource) sourceDebits.accumulateAndGet(amount, BigDecimal::add);
            else if (isCredit) destinationCredits.accumulateAndGet(amount, BigDecimal::add);
            else destinationDebits.accumulateAndGet(amount, BigDecimal::add);
        }
    }

    private static final ThreadLocal<UnmatchedVarianceAccumulator> unmatchedAccumulator = ThreadLocal.withInitial(UnmatchedVarianceAccumulator::new);

}