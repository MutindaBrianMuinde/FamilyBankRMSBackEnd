package co.ke.emtechhousee.emtr.VarianceCheck.Service;

import co.ke.emtechhousee.emtr.SystemConfigurations.CacheConfig.CaffeineCacheConfig;
import co.ke.emtechhousee.emtr.VarianceCheck.DTO.ReconData;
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
    private static final String CACHE_NAME = CaffeineCacheConfig.RECON_DATA_CACHE;
    private final CacheManager cacheManager;

    @Cacheable(value = CACHE_NAME, key = "#moduleId")
    public Map<Long, ReconData> getReconData(Long moduleId) {
        // in case of cache miss
        log.warn("Cache miss for module id: {}. Returning empty map.", moduleId);
        return new ConcurrentHashMap<>();
    }

    @CachePut(value = CACHE_NAME, key = "#moduleId")
    public Map<Long, ReconData> putReconData(Long moduleId, Map<Long, ReconData> reconData) {
        log.info("Caching recon data for module id: {} (number of GLs: {})", moduleId, reconData.size());
        return reconData;
    }

    @CacheEvict(value = CACHE_NAME, key = "#moduleId")
    public void clearModuleReconData(Long moduleId) {
        log.info("Evicted recon data for module id: {} from cache", moduleId);
    }

    @CacheEvict(value = CACHE_NAME, allEntries = true)
    public void clearAllReconData() {
        log.info("Cleared all recon data from cache");
    }
}
