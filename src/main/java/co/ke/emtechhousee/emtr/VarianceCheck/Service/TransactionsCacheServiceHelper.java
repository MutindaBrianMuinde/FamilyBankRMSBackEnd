package co.ke.emtechhousee.emtr.VarianceCheck.Service;

import co.ke.emtechhousee.emtr.VarianceCheck.DTO.ReconData;
import co.ke.emtechhousee.emtr.VarianceCheck.DTO.TransactionData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
@RequiredArgsConstructor
public class TransactionsCacheServiceHelper {
    private final TransactionsCacheService transactionsCacheService;

    public void updateGlReconData(Long moduleId, Long glId, ReconData newData) {
        Map<Long, ReconData> currentReconData = transactionsCacheService.getReconData(moduleId);

        Map<Long, ReconData> updatedReconData = new ConcurrentHashMap<>(currentReconData);
        updatedReconData.put(glId, newData);

        transactionsCacheService.putReconData(moduleId, updatedReconData);
    }

    public boolean moduleReconDataExists(Long moduleId) {
        Map<Long, ReconData> inner = transactionsCacheService.getReconData(moduleId);
        return !inner.isEmpty();
    }
}
