package co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.services;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.repository.MatchingRuleConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.models.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Optimized MatchingSimulationService
 *
 * Key optimizations:
 * 1. Pre-normalize both source lists for all columns that rules use (numeric conversion + trimming + lowercasing).
 * 2. For each rule, build a HashMap index for Source B: key -> List<Integer> (indices into sourceB list).
 * 3. For Source A, compute key and do O(1) lookups into B candidates instead of scanning all B rows.
 * 4. Avoid repeated BigDecimal/String conversions in the inner loop.
 * 5. Track matched indices in HashSet for O(1) membership checks.
 * 6. Prepare outputs in-memory and set them onto response at the end.
 */
@Service
@RequiredArgsConstructor
public class MatchingSimulationService {

    private final MatchingConfigRepository matchingConfigRepository;
    private final MatchingRuleConfigRepository matchingRuleConfigRepository;

    public SimulationResponseDTO simulateMatching(SimulationRequestDTO request) {
        // --- 1. Load and validate matching config and rules ---
        List<MatchingConfig> matchingConfigs = matchingConfigRepository.findByGlMaintenanceId(request.getGlMaintenanceId())
                .stream().filter(MatchingConfig::getStatus).collect(Collectors.toList());

        if (matchingConfigs.isEmpty()) {
            throw new RuntimeException("No active Matching Config found for GL Maintenance ID: " + request.getGlMaintenanceId());
        }
        if (matchingConfigs.size() > 1) {
            throw new RuntimeException("Multiple active Matching Configs found for GL Maintenance ID: " + request.getGlMaintenanceId());
        }

        MatchingConfig matchingConfig = matchingConfigs.get(0);

        List<MatchingRuleConfig> rules = matchingRuleConfigRepository
                .findByMatchingConfigIdOrderByPriorityAsc(matchingConfig.getId())
                .stream().filter(MatchingRuleConfig::getStatus).collect(Collectors.toList());

        if (rules.isEmpty()) {
            throw new RuntimeException("No active matching rules found for this config");
        }

        // --- 2. Prepare response skeleton ---
        SimulationResponseDTO response = new SimulationResponseDTO();
        response.setGlMaintenanceId(matchingConfig.getGlMaintenance().getId());
        response.setGlName(matchingConfig.getGlMaintenance().getGlName());
        response.setMatchingConfigId(matchingConfig.getId());
        response.setMatchingConfigName(matchingConfig.getMatchingConfigName());
        response.setMatchedRecords(new ArrayList<>());
        response.setUnmatchedSourceA(new ArrayList<>());
        response.setUnmatchedSourceB(new ArrayList<>());
        response.setRuleExecutionDetails(new ArrayList<>());

        // --- 3. Defensive: convert request lists to local lists (avoid repeated get calls) ---
        List<Map<String, Object>> sourceA = Optional.ofNullable(request.getSourceAData()).orElse(Collections.emptyList());
        List<Map<String, Object>> sourceB = Optional.ofNullable(request.getSourceBData()).orElse(Collections.emptyList());

        final int sizeA = sourceA.size();
        final int sizeB = sourceB.size();

        // --- 4. Collect all columns to normalize (both sides) across all rules ---
        Set<String> allSourceColumns = new HashSet<>();
        Set<String> allDestColumns = new HashSet<>();
        for (MatchingRuleConfig rule : rules) {
            if (rule.getSourceColumns() != null) allSourceColumns.addAll(rule.getSourceColumns());
            if (rule.getDestinationColumns() != null) allDestColumns.addAll(rule.getDestinationColumns());
        }

        // --- 5. Pre-normalize records for only the required columns ---
        List<NormalizedRecord> normalizedA = new ArrayList<>(sizeA);
        for (Map<String, Object> rec : sourceA) {
            normalizedA.add(normalizeRecord(rec, allSourceColumns));
        }
        List<NormalizedRecord> normalizedB = new ArrayList<>(sizeB);
        for (Map<String, Object> rec : sourceB) {
            normalizedB.add(normalizeRecord(rec, allDestColumns));
        }

        // --- 6. Matched index trackers (fast O(1) operations) ---
        Set<Integer> matchedA = new HashSet<>(Math.max(16, sizeA / 10));
        Set<Integer> matchedB = new HashSet<>(Math.max(16, sizeB / 10));

        List<MatchResult> matchedResults = new ArrayList<>();
        List<RuleExecutionDetail> execDetails = new ArrayList<>();

        // --- 7. Process rules in priority order (deterministic) ---
        for (MatchingRuleConfig rule : rules) {
            RuleExecutionDetail detail = new RuleExecutionDetail();
            detail.setRuleId(rule.getId());
            detail.setRuleName(rule.getMatchingRuleName());
            detail.setPriority(rule.getPriority());
            detail.setSourceAColumns(rule.getSourceColumns());
            detail.setSourceBColumns(rule.getDestinationColumns());
            detail.setTolerance(rule.getTolerance());
            detail.setExecuted(true);

            int matchesFoundByThisRule = 0;

            // Build lookup map for sourceB for this rule:
            // key -> list of B indices (Integer)
            Map<String, List<Integer>> lookupB = new HashMap<>();

            List<String> destCols = rule.getDestinationColumns();
            if (destCols == null || destCols.isEmpty()) {
                detail.setExecutionMessage("Rule has no destination columns configured.");
                detail.setRecordsMatched(0);
                execDetails.add(detail);
                continue;
            }

            // Build index of B (only include currently unmatched B records)
            for (int j = 0; j < normalizedB.size(); j++) {
                if (matchedB.contains(j)) continue;
                String key = buildKey(normalizedB.get(j), destCols);
                if (key == null) continue; // missing value in key -> cannot index
                lookupB.computeIfAbsent(key, k -> new ArrayList<>()).add(j);
            }

            List<String> sourceCols = rule.getSourceColumns();
            if (sourceCols == null || sourceCols.isEmpty()) {
                detail.setExecutionMessage("Rule has no source columns configured.");
                detail.setRecordsMatched(0);
                execDetails.add(detail);
                continue;
            }

            // For each unmatched A, compute key and probe lookupB
            for (int i = 0; i < normalizedA.size(); i++) {
                if (matchedA.contains(i)) continue;

                NormalizedRecord aRec = normalizedA.get(i);
                String keyA = buildKey(aRec, sourceCols);
                if (keyA == null) continue; // missing key parts -> can't match by this rule

                List<Integer> candidates = lookupB.get(keyA);
                if (candidates == null || candidates.isEmpty()) continue;

                // Find first candidate that truly matches (using evaluateMatch logic)
                Integer matchedBIdx = null;
                MatchCandidate candidateMatch = null;

                for (Integer bIndex : candidates) {
                    if (matchedB.contains(bIndex)) continue; // might have been matched in previous rule within same loop
                    NormalizedRecord bRec = normalizedB.get(bIndex);

                    // Evaluate match using pre-normalized values
                    candidateMatch = evaluateMatchNormalized(aRec, bRec, rule, sourceCols, destCols);
                    if (candidateMatch != null && candidateMatch.isWithinTolerance()) {
                        matchedBIdx = bIndex;
                        break;
                    }
                }

                if (matchedBIdx != null && candidateMatch != null) {
                    // Build MatchResult (avoid heavy object creation in inner loops)
                    MatchResult mr = new MatchResult();
                    mr.setMatchId(UUID.randomUUID().toString());
                    mr.setSourceARecord(aRec.original);
                    mr.setSourceBRecord(bRecFromNormalized(normalizedB.get(matchedBIdx))); // original map
                    mr.setMatchedByRule(rule.getMatchingRuleName());
                    mr.setRulePriority(rule.getPriority());
                    mr.setMatchedColumns(candidateMatch.getMatchedColumns());
                    mr.setVariance(candidateMatch.getVariance());
                    mr.setWithinTolerance(candidateMatch.isWithinTolerance());

                    matchedResults.add(mr);
                    matchedA.add(i);
                    matchedB.add(matchedBIdx);
                    matchesFoundByThisRule++;
                }
            }

            detail.setRecordsMatched(matchesFoundByThisRule);
            detail.setExecutionMessage(matchesFoundByThisRule > 0 ? "Rule matched " + matchesFoundByThisRule + " record(s)" : "No matches found with this rule");
            execDetails.add(detail);
        }

        // --- 8. Collect unmatched records quickly ---
        for (int i = 0; i < sourceA.size(); i++) {
            if (!matchedA.contains(i)) {
                UnmatchedRecord um = new UnmatchedRecord();
                um.setRecordId("SOURCE_A_" + i);
                um.setRecord(sourceA.get(i));
                um.setSource("SOURCE_A");
                um.setReasonsNotMatched(Collections.singletonList("No matching record found in Source B"));
                response.getUnmatchedSourceA().add(um);
            }
        }

        for (int j = 0; j < sourceB.size(); j++) {
            if (!matchedB.contains(j)) {
                UnmatchedRecord um = new UnmatchedRecord();
                um.setRecordId("SOURCE_B_" + j);
                um.setRecord(sourceB.get(j));
                um.setSource("SOURCE_B");
                um.setReasonsNotMatched(Collections.singletonList("No matching record found in Source A"));
                response.getUnmatchedSourceB().add(um);
            }
        }

        // --- 9. Build summary and finalize response ---
        response.setMatchedRecords(matchedResults);
        response.setRuleExecutionDetails(execDetails);

        SimulationSummary summary = new SimulationSummary();
        summary.setTotalSourceARecords(sizeA);
        summary.setTotalSourceBRecords(sizeB);
        summary.setMatchedRecords(matchedResults.size());
        summary.setUnmatchedSourceARecords(response.getUnmatchedSourceA().size());
        summary.setUnmatchedSourceBRecords(response.getUnmatchedSourceB().size());
        summary.setRulesApplied(rules.size());

        int totalRecords = Math.max(sizeA, sizeB);
        if (totalRecords > 0) {
            BigDecimal matchPercentage = BigDecimal.valueOf(matchedResults.size())
                    .multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(totalRecords), 2, RoundingMode.HALF_UP);
            summary.setMatchPercentage(matchPercentage);
        } else {
            summary.setMatchPercentage(BigDecimal.ZERO);
        }

        response.setSummary(summary);
        return response;
    }

    // --- Helper method: reconstruct original record from normalized wrapper ---
    private Map<String, Object> bRecFromNormalized(NormalizedRecord nr) {
        return nr.original;
    }

    // --- Helper: normalize a record for only specific columns ---
    private NormalizedRecord normalizeRecord(Map<String, Object> original, Set<String> columnsToNormalize) {
        NormalizedRecord nr = new NormalizedRecord();
        nr.original = original;
        nr.normalizedValues = new HashMap<>(Math.max(8, columnsToNormalize.size()));

        for (String col : columnsToNormalize) {
            Object val = original.get(col);
            if (val == null) {
                nr.normalizedValues.put(col, null);
                continue;
            }
            // Try numeric conversion once
            BigDecimal num = convertToBigDecimal(val);
            if (num != null) {
                nr.normalizedValues.put(col, num);
            } else {
                // String normalization: trim + lower
                nr.normalizedValues.put(col, val.toString().trim().toLowerCase());
            }
        }
        return nr;
    }

    /**
     * Build key using normalized values for the given columns.
     * Returns null if any required column value is missing (so we don't index or attempt to match).
     */
    private String buildKey(NormalizedRecord nr, List<String> cols) {
        StringBuilder sb = new StringBuilder(64);
        for (int k = 0; k < cols.size(); k++) {
            String col = cols.get(k);
            Object v = nr.normalizedValues.get(col);
            if (v == null) return null;
            // canonical representation
            if (v instanceof BigDecimal) {
                // Use plain string without trailing zeros for stability
                sb.append(((BigDecimal) v).stripTrailingZeros().toPlainString());
            } else {
                sb.append(v.toString());
            }
            if (k < cols.size() - 1) sb.append("|");
        }
        return sb.toString();
    }

    /**
     * Evaluate match between two pre-normalized records using the rule columns.
     * Returns MatchCandidate if all comparisons pass; else null.
     *
     * Note: This function uses values already normalized and converted once, so is very fast.
     */
    private MatchCandidate evaluateMatchNormalized(
            NormalizedRecord a,
            NormalizedRecord b,
            MatchingRuleConfig rule,
            List<String> sourceCols,
            List<String> destCols) {

        List<String> matchedCols = new ArrayList<>();
        BigDecimal totalVariance = BigDecimal.ZERO;
        boolean hasNumericComparison = false;

        for (int idx = 0; idx < sourceCols.size(); idx++) {
            String colA = sourceCols.get(idx);
            String colB = destCols.size() > idx ? destCols.get(idx) : null;
            if (colB == null) return null;

            Object va = a.normalizedValues.get(colA);
            Object vb = b.normalizedValues.get(colB);

            if (va == null || vb == null) {
                return null; // missing value -> no match for this rule
            }

            if (va instanceof BigDecimal && vb instanceof BigDecimal) {
                hasNumericComparison = true;
                BigDecimal numA = (BigDecimal) va;
                BigDecimal numB = (BigDecimal) vb;
                BigDecimal variance = numA.subtract(numB).abs();
                totalVariance = totalVariance.add(variance);

                BigDecimal tolerance = rule.getTolerance();
                if (tolerance != null) {
                    if (variance.compareTo(tolerance) > 0) {
                        return null; // exceed tolerance
                    }
                } else {
                    if (variance.compareTo(BigDecimal.ZERO) != 0) {
                        return null; // exact match required
                    }
                }

                matchedCols.add(colA);
            } else {
                // String compare (already lowercase + trimmed)
                String sa = va.toString();
                String sb = vb.toString();
                if (!sa.equals(sb)) {
                    return null;
                }
                matchedCols.add(colA);
            }
        }

        MatchCandidate candidate = new MatchCandidate();
        candidate.setSourceARecord(a.original);
        candidate.setSourceBRecord(b.original);
        candidate.setMatchedColumns(matchedCols);
        candidate.setVariance(totalVariance);
        candidate.setWithinTolerance(!hasNumericComparison || rule.getTolerance() == null || totalVariance.compareTo(rule.getTolerance()) <= 0);

        return candidate;
    }

    private BigDecimal convertToBigDecimal(Object value) {
        if (value == null) return null;
        try {
            if (value instanceof BigDecimal) return (BigDecimal) value;
            if (value instanceof Number) return BigDecimal.valueOf(((Number) value).doubleValue());
            String s = value.toString().trim().replaceAll("[,$€£¥]", "");
            if (s.isEmpty()) return null;
            return new BigDecimal(s);
        } catch (Exception ex) {
            return null;
        }
    }

    // --- Lightweight wrapper used by the optimized flow ---
    private static class NormalizedRecord {
        Map<String, Object> original;                 // original map
        Map<String, Object> normalizedValues;        // precomputed normalized values for relevant cols
    }

    // --- NOTE: keep getAvailableGlConfigs unchanged (optional) ---
    public List<Map<String, Object>> getAvailableGlConfigs() {
        List<MatchingConfig> activeConfigs = matchingConfigRepository.findByStatus(true);

        return activeConfigs.stream()
                .map(config -> {
                    Map<String, Object> glConfig = new HashMap<>();
                    glConfig.put("glMaintenanceId", config.getGlMaintenance().getId());
                    glConfig.put("glName", config.getGlMaintenance().getGlName());
                    glConfig.put("glNumber", config.getGlMaintenance().getGlNumber());
                    glConfig.put("matchingConfigId", config.getId());
                    glConfig.put("matchingConfigName", config.getMatchingConfigName());

                    // Count active rules for this config
                    long activeRules = matchingRuleConfigRepository.findByMatchingConfigId(config.getId())
                            .size();
                    glConfig.put("activeRulesCount", activeRules);

                    return glConfig;
                })
                .collect(Collectors.toList());
    }
}
