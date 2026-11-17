package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.AiReadQualitySummary;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.CachedPreview;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;

@Service
public class PreviewCacheService {

    private final ConcurrentMap<String, CachedPreview> cache = new ConcurrentHashMap<>();
    private final ScheduledExecutorService cleaner = Executors.newSingleThreadScheduledExecutor();
    private final long ttlMillis = TimeUnit.MINUTES.toMillis(15); //default is 15 minutes

    public PreviewCacheService() {
        cleaner.scheduleAtFixedRate(this::evictExpired, 1, 1, TimeUnit.MINUTES);
    }

    public String put(List<Object> headers, List<List<Object>> rows) {
        String id = UUID.randomUUID().toString();
        long expiresAt = System.currentTimeMillis() + ttlMillis;
        cache.put(id, new CachedPreview(headers, rows, expiresAt));
        return id;
    }

    public String put(List<Object> headers, List<List<Object>> rows, List<String> rawFileLines) {
        String id = UUID.randomUUID().toString();
        long expiresAt = System.currentTimeMillis() + ttlMillis;
        cache.put(id, new CachedPreview(headers, rows, rawFileLines, expiresAt));
        return id;
    }

    public String put(List<Object> headers, List<List<Object>> rows, List<String> rawFileLines,
                      AiReadQualitySummary quality) {
        String id = UUID.randomUUID().toString();
        long expiresAt = System.currentTimeMillis() + ttlMillis;
        cache.put(id, new CachedPreview(headers, rows, rawFileLines, quality, expiresAt));
        return id;
    }

    public void put(String previewId, List<Object> headers, List<List<Object>> rows) {
        long expiresAt = System.currentTimeMillis() + ttlMillis;
        cache.put(previewId, new CachedPreview(headers, rows, expiresAt));
    }

    public void put(String previewId, List<Object> headers, List<List<Object>> rows, List<String> rawFileLines) {
        long expiresAt = System.currentTimeMillis() + ttlMillis;
        cache.put(previewId, new CachedPreview(headers, rows, rawFileLines, expiresAt));
    }

    public void put(String previewId, List<Object> headers, List<List<Object>> rows, List<String> rawFileLines,
                    AiReadQualitySummary quality) {
        long expiresAt = System.currentTimeMillis() + ttlMillis;
        cache.put(previewId, new CachedPreview(headers, rows, rawFileLines, quality, expiresAt));
    }

    public Optional<CachedPreview> get(String previewId) {
        CachedPreview p = cache.get(previewId);
        if (p == null) return Optional.empty();
        if (p.isExpired()) {
            cache.remove(previewId);
            return Optional.empty();
        }
        return Optional.of(p);
    }

    public void evict(String previewId) {
        cache.remove(previewId);
    }

    private void evictExpired() {
        long now = System.currentTimeMillis();
        for (Map.Entry<String, CachedPreview> e : cache.entrySet()) {
            if (e.getValue().isExpired()) {
                cache.remove(e.getKey());
            }
        }
    }
}

