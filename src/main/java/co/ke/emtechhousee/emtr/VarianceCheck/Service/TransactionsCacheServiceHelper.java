package co.ke.emtechhousee.emtr.VarianceCheck.Service;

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

    public void updateGlTransactions(Long moduleId, Long glId, TransactionData newData) {
        Map<Long, TransactionData> currentTxs = transactionsCacheService.getTransactions(moduleId);

        Map<Long, TransactionData> updatedTxs = new ConcurrentHashMap<>(currentTxs);
        updatedTxs.put(glId, newData);

        transactionsCacheService.putTransactions(moduleId, updatedTxs);
    }

    public boolean moduleTransactionsExist(Long moduleId) {
        Map<Long, TransactionData> inner = transactionsCacheService.getTransactions(moduleId);
        return !inner.isEmpty();
    }
}
