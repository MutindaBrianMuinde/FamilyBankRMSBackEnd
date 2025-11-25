package co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.controllers;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.models.SimulationRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.models.SimulationResponseDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.services.MatchingSimulationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/matching-simulation")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class MatchingSimulationController {
    
    private final MatchingSimulationService matchingSimulationService;
    
    @PostMapping("/simulate")
    public ResponseEntity<Map<String, Object>> simulateMatching(@RequestBody SimulationRequestDTO requestDTO) {
        Map<String, Object> response = new HashMap<>();
        try {
            SimulationResponseDTO simulationResult = matchingSimulationService.simulateMatching(requestDTO);
            response.put("success", true);
            response.put("message", "Matching simulation completed successfully");
            response.put("data", simulationResult);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            response.put("data", null);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
    }
    
    @GetMapping("/sample-data")
    public ResponseEntity<Map<String, Object>> getSampleData() {
        Map<String, Object> response = new HashMap<>();
        
        // Sample Source A data (Core Banking)
        var sourceAData = java.util.List.of(
            Map.of(
                "rrn", "123456789012",
                "amount", 1000.00,
                "transaction_date", "2024-01-15",
                "account_number", "ACC001",
                "description", "Payment"
            ),
            Map.of(
                "rrn", "123456789013",
                "amount", 2500.50,
                "transaction_date", "2024-01-15",
                "account_number", "ACC002",
                "description", "Transfer"
            ),
            Map.of(
                "rrn", "123456789014",
                "amount", 500.00,
                "transaction_date", "2024-01-16",
                "account_number", "ACC003",
                "description", "Withdrawal"
            ),
            Map.of(
                "rrn", "123456789015",
                "amount", 7500.00,
                "transaction_date", "2024-01-16",
                "account_number", "ACC004",
                "description", "Deposit"
            )
        );
        
        // Sample Source B data (Third Party)
        var sourceBData = java.util.List.of(
            Map.of(
                "reference_number", "123456789012",
                "trans_amount", 1000.00,
                "date", "2024-01-15",
                "customer_account", "ACC001",
                "narration", "Payment"
            ),
            Map.of(
                "reference_number", "123456789013",
                "trans_amount", 2500.45, // Slight difference
                "date", "2024-01-15",
                "customer_account", "ACC002",
                "narration", "Transfer"
            ),
            Map.of(
                "reference_number", "123456789016", // Unmatched
                "trans_amount", 3000.00,
                "date", "2024-01-16",
                "customer_account", "ACC005",
                "narration", "Payment"
            ),
            Map.of(
                "reference_number", "123456789015",
                "trans_amount", 7500.00,
                "date", "2024-01-16",
                "customer_account", "ACC004",
                "narration", "Deposit"
            )
        );
        
        Map<String, Object> sampleData = new HashMap<>();
        sampleData.put("glMaintenanceId", 1L); // Update with actual GL Maintenance ID
        sampleData.put("sourceAData", sourceAData);
        sampleData.put("sourceBData", sourceBData);
        sampleData.put("description", "Sample data for matching simulation. " +
                "Provide the GL Maintenance ID to automatically load the matching config and rules. " +
                "Source A represents Core Banking data and Source B represents Third Party data. " +
                "Note: RRN 123456789014 exists only in Source A (unmatched), " +
                "and RRN 123456789016 exists only in Source B (unmatched).");
        
        response.put("success", true);
        response.put("message", "Sample data retrieved successfully");
        response.put("data", sampleData);
        
        return ResponseEntity.ok(response);
    }
    
    @GetMapping("/rules-guide")
    public ResponseEntity<Map<String, Object>> getRulesGuide() {
        Map<String, Object> response = new HashMap<>();
        
        Map<String, Object> guide = new HashMap<>();
        guide.put("overview", "Guide for creating matching rules for simulation");
        
        guide.put("exampleRules", java.util.List.of(
            Map.of(
                "ruleName", "Exact RRN Match",
                "sourceAColumns", java.util.List.of("rrn"),
                "sourceBColumns", java.util.List.of("reference_number"),
                "tolerance", null,
                "priority", 1,
                "description", "Matches records with identical RRN/Reference Number"
            ),
            Map.of(
                "ruleName", "RRN and Amount Match",
                "sourceAColumns", java.util.List.of("rrn", "amount"),
                "sourceBColumns", java.util.List.of("reference_number", "trans_amount"),
                "tolerance", 0.10,
                "priority", 2,
                "description", "Matches on RRN and amount with tolerance of 0.10"
            ),
            Map.of(
                "ruleName", "Account and Amount Match",
                "sourceAColumns", java.util.List.of("account_number", "amount"),
                "sourceBColumns", java.util.List.of("customer_account", "trans_amount"),
                "tolerance", 1.00,
                "priority", 3,
                "description", "Matches on account number and amount with tolerance of 1.00"
            )
        ));
        
        guide.put("columnMapping", Map.of(
            "sourceA_columns", java.util.List.of("rrn", "amount", "transaction_date", "account_number", "description"),
            "sourceB_columns", java.util.List.of("reference_number", "trans_amount", "date", "customer_account", "narration"),
            "note", "Ensure columns match in order when creating rules"
        ));
        
        guide.put("toleranceInfo", Map.of(
            "description", "Tolerance allows for small differences in numeric values",
            "examples", java.util.List.of(
                "tolerance = 0: Exact match required",
                "tolerance = 0.10: Allows difference up to 0.10",
                "tolerance = 1.00: Allows difference up to 1.00",
                "tolerance = null: Only applies to non-numeric columns"
            )
        ));
        
        guide.put("priorityInfo", Map.of(
            "description", "Rules are applied in priority order (lower number = higher priority)",
            "note", "Once a record is matched, it won't be considered for subsequent rules"
        ));
        
        response.put("success", true);
        response.put("message", "Rules guide retrieved successfully");
        response.put("data", guide);
        
        return ResponseEntity.ok(response);
    }
    
    @GetMapping("/available-gl-configs")
    public ResponseEntity<Map<String, Object>> getAvailableGlConfigs() {
        Map<String, Object> response = new HashMap<>();
        try {
            // This endpoint helps users see which GL Maintenance IDs have matching configs
            var allConfigs = matchingSimulationService.getAvailableGlConfigs();
            response.put("success", true);
            response.put("message", "Available GL configurations retrieved successfully");
            response.put("data", allConfigs);
            response.put("note", "Use the glMaintenanceId from these configs when running simulations");
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
}