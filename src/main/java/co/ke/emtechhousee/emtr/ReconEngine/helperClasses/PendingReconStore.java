package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.PendingRecon;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class PendingReconStore {
    private final Map<Long, PendingRecon> pending = new ConcurrentHashMap<>();

    public void put(Long moduleTypeId, PendingRecon value) {
        pending.put(moduleTypeId, value);
    }

    public PendingRecon get(Long moduleTypeId) {
        return pending.get(moduleTypeId);
    }

    public PendingRecon take(Long moduleTypeId) {
        return pending.remove(moduleTypeId);
    }

    public boolean isPending(Long moduleTypeId) {
        return pending.containsKey(moduleTypeId);
    }

}
