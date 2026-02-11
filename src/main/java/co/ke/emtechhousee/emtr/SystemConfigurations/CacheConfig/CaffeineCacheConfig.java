package co.ke.emtechhousee.emtr.SystemConfigurations.CacheConfig;

import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

@Configuration
@EnableCaching
@Slf4j
public class CaffeineCacheConfig {
    public static final String MODULE_TRANSACTIONS_CACHE = "moduleTransactions";

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager(
                MODULE_TRANSACTIONS_CACHE
        );

        cacheManager.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(10, TimeUnit.MINUTES)
                .maximumSize(100)
                .recordStats()
                .removalListener((key, value, cause) ->
                        log.warn("Cache eviction - moduleTypeId: {}, cause: {}", key, cause)
                )
        );

        return cacheManager;
    }
}
