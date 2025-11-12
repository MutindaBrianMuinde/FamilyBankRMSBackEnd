package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.controller;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.MatchingConfigRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.services.MatchingConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/matching-configs")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class MatchingConfigController {
    
    private final MatchingConfigService matchingConfigService;
    
    @PostMapping
    public ResponseEntity<Map<String, Object>> createMatchingConfig(@RequestBody MatchingConfigRequestDTO requestDTO) {
        Map<String, Object> response = new HashMap<>();
        try {
            MatchingConfig matchingConfig = matchingConfigService.createMatchingConfig(requestDTO);
            response.put("success", true);
            response.put("message", "Matching Config created successfully");
            response.put("data", matchingConfig);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
    }
    
    @GetMapping
    public ResponseEntity<Map<String, Object>> getAllMatchingConfigs() {
        Map<String, Object> response = new HashMap<>();
        try {
            List<MatchingConfig> matchingConfigs = matchingConfigService.getAllMatchingConfigs();
            response.put("success", true);
            response.put("message", "Matching Configs retrieved successfully");
            response.put("data", matchingConfigs);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    @GetMapping("/active")
    public ResponseEntity<Map<String, Object>> getActiveMatchingConfigs() {
        Map<String, Object> response = new HashMap<>();
        try {
            List<MatchingConfig> matchingConfigs = matchingConfigService.getActiveMatchingConfigs();
            response.put("success", true);
            response.put("message", "Active Matching Configs retrieved successfully");
            response.put("data", matchingConfigs);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> getMatchingConfigById(@PathVariable Long id) {
        Map<String, Object> response = new HashMap<>();
        try {
            MatchingConfig matchingConfig = matchingConfigService.getMatchingConfigById(id);
            response.put("success", true);
            response.put("message", "Matching Config retrieved successfully");
            response.put("data", matchingConfig);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
        }
    }
    
    @GetMapping("/gl-maintenance/{glMaintenanceId}")
    public ResponseEntity<Map<String, Object>> getMatchingConfigsByGlMaintenanceId(@PathVariable Long glMaintenanceId) {
        Map<String, Object> response = new HashMap<>();
        try {
            List<MatchingConfig> matchingConfigs = matchingConfigService.getMatchingConfigsByGlMaintenanceId(glMaintenanceId);
            response.put("success", true);
            response.put("message", "Matching Configs retrieved successfully");
            response.put("data", matchingConfigs);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    @PutMapping("/{id}")
    public ResponseEntity<Map<String, Object>> updateMatchingConfig(@PathVariable Long id, @RequestBody MatchingConfigRequestDTO requestDTO) {
        Map<String, Object> response = new HashMap<>();
        try {
            MatchingConfig matchingConfig = matchingConfigService.updateMatchingConfig(id, requestDTO);
            response.put("success", true);
            response.put("message", "Matching Config updated successfully");
            response.put("data", matchingConfig);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
    }
    
    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> deleteMatchingConfig(@PathVariable Long id) {
        Map<String, Object> response = new HashMap<>();
        try {
            matchingConfigService.deleteMatchingConfig(id);
            response.put("success", true);
            response.put("message", "Matching Config deleted successfully (soft delete)");
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
    }
    
    @DeleteMapping("/{id}/hard")
    public ResponseEntity<Map<String, Object>> hardDeleteMatchingConfig(@PathVariable Long id) {
        Map<String, Object> response = new HashMap<>();
        try {
            matchingConfigService.hardDeleteMatchingConfig(id);
            response.put("success", true);
            response.put("message", "Matching Config permanently deleted");
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
    }
}