package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.models.VarianceTracker;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.VarianceTrackerRepository;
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

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persistAllVariances(List<GlMaintenance> gls, Date reconDate) {
        ConcurrentHashMap<Long, GlVarianceAccumulator> accumulators = varianceAccumulators.get();
        List<VarianceTracker> trackers = new ArrayList<>();

        for (GlMaintenance gl : gls) {
            GlVarianceAccumulator accumulator = accumulators.get(gl.getId());
            if (accumulator != null) {
                BigDecimal variance = accumulator.calculateVariance();
                trackers.add(VarianceTracker.builder()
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
    }
}