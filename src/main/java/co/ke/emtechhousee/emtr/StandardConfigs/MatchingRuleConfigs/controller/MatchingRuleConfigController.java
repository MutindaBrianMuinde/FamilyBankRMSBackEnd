package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.controller;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.MatchingRuleConfigRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.service.MatchingRuleConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/matching-rule-configs")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class MatchingRuleConfigController {
    
    private final MatchingRuleConfigService matchingRuleConfigService;
    
    @PostMapping
    public ResponseEntity<Map<String, Object>> createMatchingRuleConfig(@RequestBody MatchingRuleConfigRequestDTO requestDTO) {
        Map<String, Object> response = new HashMap<>();
        try {
            MatchingRuleConfig matchingRuleConfig = matchingRuleConfigService.createMatchingRuleConfig(requestDTO);
            response.put("success", true);
            response.put("message", "Matching Rule Config created successfully");
            response.put("data", matchingRuleConfig);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
    }
    
    @GetMapping
    public ResponseEntity<Map<String, Object>> getAllMatchingRuleConfigs() {
        Map<String, Object> response = new HashMap<>();
        try {
            List<MatchingRuleConfig> matchingRuleConfigs = matchingRuleConfigService.getAllMatchingRuleConfigs();
            response.put("success", true);
            response.put("message", "Matching Rule Configs retrieved successfully");
            response.put("data", matchingRuleConfigs);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    @GetMapping("/active")
    public ResponseEntity<Map<String, Object>> getActiveMatchingRuleConfigs() {
        Map<String, Object> response = new HashMap<>();
        try {
            List<MatchingRuleConfig> matchingRuleConfigs = matchingRuleConfigService.getActiveMatchingRuleConfigs();
            response.put("success", true);
            response.put("message", "Active Matching Rule Configs retrieved successfully");
            response.put("data", matchingRuleConfigs);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> getMatchingRuleConfigById(@PathVariable Long id) {
        Map<String, Object> response = new HashMap<>();
        try {
            MatchingRuleConfig matchingRuleConfig = matchingRuleConfigService.getMatchingRuleConfigById(id);
            response.put("success", true);
            response.put("message", "Matching Rule Config retrieved successfully");
            response.put("data", matchingRuleConfig);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
        }
    }
    
    @GetMapping("/matching-config/{matchingConfigId}")
    public ResponseEntity<Map<String, Object>> getMatchingRuleConfigsByMatchingConfigId(@PathVariable Long matchingConfigId) {
        Map<String, Object> response = new HashMap<>();
        try {
            List<MatchingRuleConfig> matchingRuleConfigs = matchingRuleConfigService.getMatchingRuleConfigsByMatchingConfigId(matchingConfigId);
            response.put("success", true);
            response.put("message", "Matching Rule Configs retrieved successfully");
            response.put("data", matchingRuleConfigs);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    @GetMapping("/matching-config/{matchingConfigId}/active")
    public ResponseEntity<Map<String, Object>> getActiveMatchingRuleConfigsByMatchingConfigId(@PathVariable Long matchingConfigId) {
        Map<String, Object> response = new HashMap<>();
        try {
            List<MatchingRuleConfig> matchingRuleConfigs = matchingRuleConfigService.getActiveMatchingRuleConfigsByMatchingConfigId(matchingConfigId);
            response.put("success", true);
            response.put("message", "Active Matching Rule Configs retrieved successfully");
            response.put("data", matchingRuleConfigs);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    @GetMapping("/matching-config/{matchingConfigId}/ordered")
    public ResponseEntity<Map<String, Object>> getMatchingRuleConfigsByMatchingConfigIdOrderedByPriority(@PathVariable Long matchingConfigId) {
        Map<String, Object> response = new HashMap<>();
        try {
            List<MatchingRuleConfig> matchingRuleConfigs = matchingRuleConfigService.getMatchingRuleConfigsByMatchingConfigIdOrderedByPriority(matchingConfigId);
            response.put("success", true);
            response.put("message", "Matching Rule Configs retrieved successfully (ordered by priority)");
            response.put("data", matchingRuleConfigs);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    @GetMapping("/matching-config/{matchingConfigId}/next-priority")
    public ResponseEntity<Map<String, Object>> getNextPriority(@PathVariable Long matchingConfigId) {
        Map<String, Object> response = new HashMap<>();
        try {
            Integer nextPriority = matchingRuleConfigService.getNextPriority(matchingConfigId);
            response.put("success", true);
            response.put("message", "Next priority retrieved successfully");
            response.put("data", nextPriority);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    @PutMapping("/{id}")
    public ResponseEntity<Map<String, Object>> updateMatchingRuleConfig(
            @PathVariable Long id, 
            @RequestBody MatchingRuleConfigRequestDTO requestDTO) {
        Map<String, Object> response = new HashMap<>();
        try {
            MatchingRuleConfig matchingRuleConfig = matchingRuleConfigService.updateMatchingRuleConfig(id, requestDTO);
            response.put("success", true);
            response.put("message", "Matching Rule Config updated successfully");
            response.put("data", matchingRuleConfig);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
    }
    
    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> deleteMatchingRuleConfig(@PathVariable Long id, @RequestParam String deletedBy) {
        Map<String, Object> response = new HashMap<>();
        try {
            matchingRuleConfigService.deleteMatchingRuleConfig(id);
            response.put("success", true);
            response.put("message", "Matching Rule Config deleted successfully (soft delete)");
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
    }
    
    @DeleteMapping("/{id}/hard")
    public ResponseEntity<Map<String, Object>> hardDeleteMatchingRuleConfig(@PathVariable Long id) {
        Map<String, Object> response = new HashMap<>();
        try {
            matchingRuleConfigService.hardDeleteMatchingRuleConfig(id);
            response.put("success", true);
            response.put("message", "Matching Rule Config permanently deleted");
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
    }
}