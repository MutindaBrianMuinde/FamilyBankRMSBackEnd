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
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MatchingSimulationService {
    
    private final MatchingConfigRepository matchingConfigRepository;
    private final MatchingRuleConfigRepository matchingRuleConfigRepository;
    
    public SimulationResponseDTO simulateMatching(SimulationRequestDTO request) {
        // Find matching config by GL Maintenance ID
        List<MatchingConfig> matchingConfigs = matchingConfigRepository.findByGlMaintenanceId(request.getGlMaintenanceId())
                .stream()
                .filter(MatchingConfig::getStatus)
                .collect(Collectors.toList());
        
        if (matchingConfigs.isEmpty()) {
            throw new RuntimeException("No active Matching Config found for GL Maintenance ID: " + request.getGlMaintenanceId());
        }
        
        if (matchingConfigs.size() > 1) {
            throw new RuntimeException("Multiple active Matching Configs found for GL Maintenance ID: " + request.getGlMaintenanceId() + 
                    ". Please ensure only one active config exists per GL.");
        }
        
        MatchingConfig matchingConfig = matchingConfigs.get(0);
        
        // Get all active rules ordered by priority
        List<MatchingRuleConfig> rules = matchingRuleConfigRepository
                .findByMatchingConfigIdOrderByPriorityAsc(matchingConfig.getId())
                .stream()
                .filter(MatchingRuleConfig::getStatus)
                .collect(Collectors.toList());
        
        if (rules.isEmpty()) {
            throw new RuntimeException("No active matching rules found for this config");
        }
        
        // Initialize response
        SimulationResponseDTO response = new SimulationResponseDTO();
        response.setGlMaintenanceId(matchingConfig.getGlMaintenance().getId());
        response.setGlName(matchingConfig.getGlMaintenance().getGlName());
        response.setMatchingConfigId(matchingConfig.getId());
        response.setMatchingConfigName(matchingConfig.getMatchingConfigName());
        response.setSourceA(matchingConfig.getSourceA().toString());
        response.setSourceB(matchingConfig.getSourceB().toString());
        response.setMatchedRecords(new ArrayList<>());
        response.setUnmatchedSourceA(new ArrayList<>());
        response.setUnmatchedSourceB(new ArrayList<>());
        response.setRuleExecutionDetails(new ArrayList<>());
        
        // Track which records have been matched
        Set<Integer> matchedSourceAIndices = new HashSet<>();
        Set<Integer> matchedSourceBIndices = new HashSet<>();
        
        // Apply each rule in priority order
        for (MatchingRuleConfig rule : rules) {
            RuleExecutionDetail executionDetail = new RuleExecutionDetail();
            executionDetail.setRuleId(rule.getId());
            executionDetail.setRuleName(rule.getMatchingRuleName());
            executionDetail.setPriority(rule.getPriority());
            executionDetail.setSourceAColumns(rule.getSourceAColumns());
            executionDetail.setSourceBColumns(rule.getSourceBColumns());
            executionDetail.setTolerance(rule.getTolerance());
            executionDetail.setExecuted(true);
            
            int matchesFoundByThisRule = 0;
            
            // Try to match unmatched records
            for (int i = 0; i < request.getSourceAData().size(); i++) {
                if (matchedSourceAIndices.contains(i)) continue;
                
                Map<String, Object> sourceARecord = request.getSourceAData().get(i);
                
                for (int j = 0; j < request.getSourceBData().size(); j++) {
                    if (matchedSourceBIndices.contains(j)) continue;
                    
                    Map<String, Object> sourceBRecord = request.getSourceBData().get(j);
                    
                    // Check if records match based on this rule
                    MatchCandidate candidate = evaluateMatch(sourceARecord, sourceBRecord, rule);
                    
                    if (candidate != null) {
                        // Records match!
                        MatchResult matchResult = new MatchResult();
                        matchResult.setMatchId(UUID.randomUUID().toString());
                        matchResult.setSourceARecord(sourceARecord);
                        matchResult.setSourceBRecord(sourceBRecord);
                        matchResult.setMatchedByRule(rule.getMatchingRuleName());
                        matchResult.setRulePriority(rule.getPriority());
                        matchResult.setMatchedColumns(candidate.getMatchedColumns());
                        matchResult.setVariance(candidate.getVariance());
                        matchResult.setWithinTolerance(candidate.isWithinTolerance());
                        
                        response.getMatchedRecords().add(matchResult);
                        matchedSourceAIndices.add(i);
                        matchedSourceBIndices.add(j);
                        matchesFoundByThisRule++;
                        break; // Move to next source A record
                    }
                }
            }
            
            executionDetail.setRecordsMatched(matchesFoundByThisRule);
            executionDetail.setExecutionMessage(
                matchesFoundByThisRule > 0 
                    ? "Rule matched " + matchesFoundByThisRule + " record(s)"
                    : "No matches found with this rule"
            );
            response.getRuleExecutionDetails().add(executionDetail);
        }
        
        // Collect unmatched records
        for (int i = 0; i < request.getSourceAData().size(); i++) {
            if (!matchedSourceAIndices.contains(i)) {
                UnmatchedRecord unmatched = new UnmatchedRecord();
                unmatched.setRecordId("SOURCE_A_" + i);
                unmatched.setRecord(request.getSourceAData().get(i));
                unmatched.setSource("SOURCE_A");
                unmatched.setReasonsNotMatched(Arrays.asList("No matching record found in Source B"));
                response.getUnmatchedSourceA().add(unmatched);
            }
        }
        
        for (int j = 0; j < request.getSourceBData().size(); j++) {
            if (!matchedSourceBIndices.contains(j)) {
                UnmatchedRecord unmatched = new UnmatchedRecord();
                unmatched.setRecordId("SOURCE_B_" + j);
                unmatched.setRecord(request.getSourceBData().get(j));
                unmatched.setSource("SOURCE_B");
                unmatched.setReasonsNotMatched(Arrays.asList("No matching record found in Source A"));
                response.getUnmatchedSourceB().add(unmatched);
            }
        }
        
        // Calculate summary
        SimulationSummary summary = new SimulationSummary();
        summary.setTotalSourceARecords(request.getSourceAData().size());
        summary.setTotalSourceBRecords(request.getSourceBData().size());
        summary.setMatchedRecords(response.getMatchedRecords().size());
        summary.setUnmatchedSourceARecords(response.getUnmatchedSourceA().size());
        summary.setUnmatchedSourceBRecords(response.getUnmatchedSourceB().size());
        summary.setRulesApplied(rules.size());
        
        // Calculate match percentage
        int totalRecords = Math.max(request.getSourceAData().size(), request.getSourceBData().size());
        if (totalRecords > 0) {
            BigDecimal matchPercentage = BigDecimal.valueOf(response.getMatchedRecords().size())
                    .multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(totalRecords), 2, RoundingMode.HALF_UP);
            summary.setMatchPercentage(matchPercentage);
        } else {
            summary.setMatchPercentage(BigDecimal.ZERO);
        }
        
        response.setSummary(summary);
        return response;
    }
    
    private MatchCandidate evaluateMatch(Map<String, Object> sourceARecord, 
                                        Map<String, Object> sourceBRecord, 
                                        MatchingRuleConfig rule) {
        List<String> matchedColumns = new ArrayList<>();
        BigDecimal totalVariance = BigDecimal.ZERO;
        boolean hasNumericComparison = false;
        
        // Check each column pair
        for (int i = 0; i < rule.getSourceAColumns().size(); i++) {
            String columnA = rule.getSourceAColumns().get(i);
            String columnB = rule.getSourceBColumns().get(i);
            
            Object valueA = sourceARecord.get(columnA);
            Object valueB = sourceBRecord.get(columnB);
            
            // Handle null values
            if (valueA == null || valueB == null) {
                return null; // No match if any value is null
            }
            
            // Try numeric comparison first
            try {
                BigDecimal numA = convertToBigDecimal(valueA);
                BigDecimal numB = convertToBigDecimal(valueB);
                
                if (numA != null && numB != null) {
                    hasNumericComparison = true;
                    BigDecimal variance = numA.subtract(numB).abs();
                    totalVariance = totalVariance.add(variance);
                    
                    // Check if within tolerance
                    if (rule.getTolerance() != null) {
                        if (variance.compareTo(rule.getTolerance()) > 0) {
                            return null; // Exceeds tolerance
                        }
                    } else {
                        // Exact match required for numeric values if no tolerance
                        if (variance.compareTo(BigDecimal.ZERO) != 0) {
                            return null;
                        }
                    }
                    
                    matchedColumns.add(columnA);
                    continue;
                }
            } catch (Exception e) {
                // Not numeric, fall through to string comparison
            }
            
            // String comparison (case-insensitive)
            String strA = valueA.toString().trim().toLowerCase();
            String strB = valueB.toString().trim().toLowerCase();
            
            if (!strA.equals(strB)) {
                return null; // No match
            }
            
            matchedColumns.add(columnA);
        }
        
        // All columns matched!
        MatchCandidate candidate = new MatchCandidate();
        candidate.setSourceARecord(sourceARecord);
        candidate.setSourceBRecord(sourceBRecord);
        candidate.setMatchedColumns(matchedColumns);
        candidate.setVariance(totalVariance);
        candidate.setWithinTolerance(
            !hasNumericComparison || 
            rule.getTolerance() == null || 
            totalVariance.compareTo(rule.getTolerance()) <= 0
        );
        
        return candidate;
    }
    
    private BigDecimal convertToBigDecimal(Object value) {
        if (value == null) return null;
        
        try {
            if (value instanceof BigDecimal) {
                return (BigDecimal) value;
            } else if (value instanceof Number) {
                return BigDecimal.valueOf(((Number) value).doubleValue());
            } else if (value instanceof String) {
                String str = ((String) value).trim();
                // Remove common currency symbols and commas
                str = str.replaceAll("[,$€£¥]", "");
                return new BigDecimal(str);
            }
        } catch (Exception e) {
            return null;
        }
        
        return null;
    }
    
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
                    glConfig.put("sourceA", config.getSourceA().toString());
                    glConfig.put("sourceB", config.getSourceB().toString());
                    
                    // Count active rules for this config
                    long activeRules = matchingRuleConfigRepository.findByMatchingConfigId(config.getId())
                            .size();
                    glConfig.put("activeRulesCount", activeRules);
                    
                    return glConfig;
                })
                .collect(Collectors.toList());
    }
}