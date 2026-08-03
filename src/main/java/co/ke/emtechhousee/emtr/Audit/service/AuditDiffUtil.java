package co.ke.emtechhousee.emtr.Audit.service;

import co.ke.emtechhousee.emtr.Audit.model.AuditFieldChange;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Utility that compares two objects (before / after) and returns a list of
 * AuditFieldChange records describing every field whose value changed.
 *
 * <h3>How it works</h3>
 * <ol>
 *   <li>Both objects are serialised to a {@code Map<String, Object>} via Jackson.
 *       This handles POJOs, DTOs, JPA entities, and plain Maps equally.</li>
 *   <li>Every key present in either map is compared.
 *       Keys only in {@code before} → "deleted" (after = null).
 *       Keys only in {@code after}  → "added"   (before = null).
 *       Keys in both → compared with {@code Objects.equals()}; if different,
 *       a change record is created.</li>
 * </ol>
 *
 * <h3>Usage</h3>
 * <pre>{@code
 * // Comparing two DTOs / entities
 * List<AuditFieldChange> changes = AuditDiffUtil.diff(beforeEntity, afterEntity);
 *
 * // Ignoring specific fields (e.g. audit timestamps)
 * List<AuditFieldChange> changes = AuditDiffUtil.diff(before, after,
 *         "updatedAt", "version");
 * }</pre>
 */
@Slf4j
public class AuditDiffUtil {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .findAndRegisterModules();

    private AuditDiffUtil() {}

    public static List<AuditFieldChange> diff(Object before, Object after, String... ignoreFields) {
        Map<String, Object> beforeMap = toMap(before);
        Map<String, Object> afterMap  = toMap(after);

        java.util.Set<String> ignored = ignoreFields != null
                ? java.util.Set.of(ignoreFields)
                : java.util.Set.of();

        List<AuditFieldChange> changes = new ArrayList<>();

        java.util.Set<String> allKeys = new java.util.HashSet<>();
        allKeys.addAll(beforeMap.keySet());
        allKeys.addAll(afterMap.keySet());

        for (String key : allKeys) {
            if (ignored.contains(key)) continue;

            Object b = beforeMap.get(key);
            Object a = afterMap.get(key);

            if (!Objects.equals(b, a)) {
                changes.add(AuditFieldChange.builder()
                        .field(key)
                        .before(b)
                        .after(a)
                        .build());
            }
        }

        changes.sort(java.util.Comparator.comparing(AuditFieldChange::getField));
        return changes;
    }

    public static List<AuditFieldChange> diff(Object before, Object after) {
        return diff(before, after, (String[]) null);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> toMap(Object obj) {
        if (obj == null) return Map.of();
        if (obj instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        try {
            String json = MAPPER.writeValueAsString(obj);
            return MAPPER.readValue(json,
                    MAPPER.getTypeFactory().constructMapType(
                            java.util.LinkedHashMap.class,
                            String.class,
                            Object.class));
        } catch (Exception e) {
            log.warn("AuditDiffUtil: could not serialise {} — returning empty map. Reason: {}",
                    obj.getClass().getSimpleName(), e.getMessage());
            return Map.of();
        }
    }
}
