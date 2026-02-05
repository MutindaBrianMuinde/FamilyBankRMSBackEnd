package co.ke.emtechhousee.emtr.VarianceCheck.Service;

import co.ke.emtechhousee.emtr.SystemConfigurations.CacheConfig.CaffeineCacheConfig;
import co.ke.emtechhousee.emtr.VarianceCheck.DTO.TransactionData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
@RequiredArgsConstructor
public class TransactionsCacheService {
    private static final String CACHE_NAME = CaffeineCacheConfig.MODULE_TRANSACTIONS_CACHE;
    private final CacheManager cacheManager;

    @Cacheable(value = CACHE_NAME, key = "#moduleId")
    public Map<Long, TransactionData> getTransactions(Long moduleId) {
        // in case of cache miss
        log.warn("Cache miss for module id: {}. Returning empty map.", moduleId);
        return new ConcurrentHashMap<>();
    }

    @CachePut(value = CACHE_NAME, key = "#moduleId")
    public void putTransactions(Long moduleId, Map<Long, TransactionData> transactions) {
        log.info("Caching transactions for module id: {} (number of GLs: {})", moduleId, transactions.size());
    }

    @CacheEvict(value = CACHE_NAME, key = "#moduleId")
    public void clearModuleTransactions(Long moduleId) {
        log.info("Evicted transactions for module id: {} from cache", moduleId);
    }

    @CacheEvict(value = CACHE_NAME, allEntries = true)
    public void clearAllTransactions() {
        log.info("Cleared all transactions from cache");
    }
}
