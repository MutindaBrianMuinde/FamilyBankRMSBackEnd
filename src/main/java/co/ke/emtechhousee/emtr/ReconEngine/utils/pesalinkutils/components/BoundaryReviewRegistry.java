package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.components;

import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos.BoundaryDecisionMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
@Slf4j
public class BoundaryReviewRegistry {

    private final ConcurrentHashMap<String, SynchronousQueue<BoundaryDecisionMessage>> pending = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Set<String>> validTranIdsByKey = new ConcurrentHashMap<>();

    private static final long TIMEOUT_SECONDS = 120;

    public BoundaryDecisionMessage waitForDecision(
            Long moduleTypeId, Long sessionId, String reconDate, Set<String> validTranIds)
            throws TimeoutException, InterruptedException {

        String key = buildKey(moduleTypeId, sessionId, reconDate);
        validTranIdsByKey.put(key, validTranIds);
        SynchronousQueue<BoundaryDecisionMessage> queue = new SynchronousQueue<>();
        pending.put(key, queue);

        log.info("Serial review recon thread waiting for user decision. " +
                "key=[{}] timeout={}s", key, TIMEOUT_SECONDS);
        try {
            BoundaryDecisionMessage decision = queue.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (decision == null) {
                throw new TimeoutException("No serial decision received within " + TIMEOUT_SECONDS + " seconds for key=[" + key + "]. " + "Recon aborted — retry required.");
            }
            log.info("Serial review decision received for key=[{}] " + "tranId=[{}]", key, decision.boundaryTranId());
            return decision;
        } finally {
            pending.remove(key);
            validTranIdsByKey.remove(key);
        }
    }



    public boolean submitDecision(BoundaryDecisionMessage decision) {
        String key = buildKey(decision.moduleTypeId(), decision.sessionId(), decision.reconDate());

        SynchronousQueue<BoundaryDecisionMessage> queue = pending.get(key);
        if (queue == null) {
            return false;
        }

        boolean offered = queue.offer(decision);
        if (!offered) {
        }
        return offered;
    }

    public boolean hasPendingReview(Long moduleTypeId, Long sessionId, String reconDate) {
        return pending.containsKey(buildKey(moduleTypeId, sessionId, reconDate));
    }

    private String buildKey(Long moduleTypeId, Long sessionId, String reconDate) {
        return moduleTypeId + ":" + sessionId + ":" + reconDate;
    }

    public boolean isValidTranId(Long moduleTypeId, Long sessionId,
                                 String reconDate, String tranId) {
        String key = buildKey(moduleTypeId, sessionId, reconDate);
        Set<String> valid = validTranIdsByKey.get(key);
        return valid != null && valid.contains(tranId);
    }
}