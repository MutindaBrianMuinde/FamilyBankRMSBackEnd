package co.ke.emtechhousee.emtr.Utils.Httum;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.dto.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/httum-config")
@RequiredArgsConstructor
@Slf4j
public class HttumConfigController {

    private final HttumConfigService httumConfigService;

    @GetMapping("/module-types")
    public ResponseEntity<?> getDistinctModuleTypes() {
        try {
            log.info("Fetching distinct module types");
            List<ModuleTypeDto> moduleTypes = httumConfigService.getDistinctModuleTypesFromTransactions();
            log.info("Found {} module types", moduleTypes.size());
            return ResponseEntity.ok(moduleTypes);
        } catch (Exception e) {
            log.error("Error fetching module types", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(createErrorResponse("Error fetching module types: " + e.getMessage()));
        }
    }

    @GetMapping("/available-columns")
    public ResponseEntity<?> getAvailableColumns() {
        try {
            log.info("Fetching available columns");
            AvailableColumnsDto columns = httumConfigService.getAvailableColumns();
            log.info("Found {} columns", columns.getColumns().size());
            return ResponseEntity.ok(columns);
        } catch (Exception e) {
            log.error("Error fetching available columns", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(createErrorResponse("Error fetching available columns: " + e.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<?> createConfig(@Valid @RequestBody CreateHttumConfigRequest request) {
        try {
            log.info("Creating HTTUM config: {}", request);

            // Additional validation
            if (request.getModuleTypeId() == null) {
                return ResponseEntity.badRequest()
                        .body(createErrorResponse("Module Type ID cannot be null"));
            }

            if (request.getSourceType() == null) {
                return ResponseEntity.badRequest()
                        .body(createErrorResponse("Source Type cannot be null"));
            }

            if (request.getCustomerAccountColumn() == null || request.getCustomerAccountColumn().trim().isEmpty()) {
                return ResponseEntity.badRequest()
                        .body(createErrorResponse("Customer Account Column cannot be null or empty"));
            }

            if (request.getGlEntryConfigs() == null || request.getGlEntryConfigs().isEmpty()) {
                return ResponseEntity.badRequest()
                        .body(createErrorResponse("At least one GL entry configuration is required"));
            }

            HttumConfigDto config = httumConfigService.createConfig(request);
            log.info("Config created successfully with ID: {}", config.getId());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(successResponse("HTTUM config created successfully"));


        } catch (IllegalArgumentException e) {
            log.error("Validation error: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(createErrorResponse(e.getMessage()));
        } catch (IllegalStateException e) {
            log.error("State error: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(createErrorResponse(e.getMessage()));
        } catch (Exception e) {
            log.error("Unexpected error creating config", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(createErrorResponse("Error creating config: " + e.getMessage()));
        }
    }

    @PutMapping("/update/{id}")
    public ResponseEntity<?> updateConfig(
            @PathVariable Long id,
            @Valid @RequestBody UpdateHttumConfigRequest request) {
        try {
            log.info("Updating HTTUM config ID {}: {}", id, request);
            HttumConfigDto config = httumConfigService.updateConfig(id, request);
            log.info("Config updated successfully");
            return ResponseEntity.ok(
                    successResponse("HTTUM config updated successfully")
            );
        } catch (IllegalArgumentException e) {
            log.error("Validation error: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(createErrorResponse(e.getMessage()));
        } catch (IllegalStateException e) {
            log.error("State error: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(createErrorResponse(e.getMessage()));
        } catch (Exception e) {
            log.error("Unexpected error updating config", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(createErrorResponse("Error updating config: " + e.getMessage()));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getConfigById(@PathVariable Long id) {
        try {
            log.info("Fetching HTTUM config ID: {}", id);
            HttumConfigDto config = httumConfigService.getConfigById(id);
            return ResponseEntity.ok(config);
        } catch (IllegalArgumentException e) {
            log.error("Config not found: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(createErrorResponse(e.getMessage()));
        } catch (Exception e) {
            log.error("Error fetching config", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(createErrorResponse("Error fetching config: " + e.getMessage()));
        }
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<?> approveConfig(@PathVariable Long id) {
        try {
            log.info("Approving HTTUM config ID: {}", id);

            httumConfigService.approveConfig(id);

            log.info("Config approved successfully");
            return ResponseEntity.ok(
                    successResponse("HTTUM config approved successfully")
            );

        } catch (IllegalArgumentException e) {
            log.error("Validation error: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(createErrorResponse(e.getMessage()));

        } catch (IllegalStateException e) {
            log.error("State error: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(createErrorResponse(e.getMessage()));

        } catch (Exception e) {
            log.error("Unexpected error approving config", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(createErrorResponse("Error approving config"));
        }
    }





    @DeleteMapping("/delete/{id}")
    public ResponseEntity<?> deleteConfig(@PathVariable Long id) {
        try {
            log.info("Deleting HTTUM config ID: {}", id);
            httumConfigService.deleteConfig(id);
            log.info("Config deleted successfully");
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(successResponse("HTTUM config delete request submitted for approval"));
        } catch (IllegalArgumentException e) {
            log.error("Validation error: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(createErrorResponse(e.getMessage()));
        } catch (IllegalStateException e) {
            log.error("State error: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(createErrorResponse(e.getMessage()));
        } catch (Exception e) {
            log.error("Unexpected error deleting config", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(createErrorResponse("Error deleting config: " + e.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<?> getConfigs(
            @RequestParam(required = false) HttumConfig.ApprovalStatus status
    ) {
        try {
            log.info("Fetching HTTUM configs with status: {}", status);

            List<HttumConfigDto> configs = httumConfigService.getConfigs(status);

            log.info("Found {} configs", configs.size());
            return ResponseEntity.ok(configs);

        } catch (Exception e) {
            log.error("Error fetching configs", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(createErrorResponse("Error fetching configs: " + e.getMessage()));
        }
    }

    private Map<String, Object> createErrorResponse(String message) {
        Map<String, Object> error = new HashMap<>();
        error.put("error", message);
        error.put("timestamp", System.currentTimeMillis());
        return error;
    }
    private Map<String, Object> successResponse(String message) {
        Map<String, Object> response = new HashMap<>();
        response.put("message", message);
        response.put("timestamp", System.currentTimeMillis());
        return response;
    }

    // Controller
    @GetMapping("/search/config")
    public ResponseEntity<?> searchHttmRecord(
            @RequestParam int page,
            @RequestParam int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false, defaultValue = "") String searchValue
    ) {
        try {
            EntityResponseHttum response = httumConfigService.searchHttm(
                    page, size, status, searchValue
            );
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Caught exception ", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", e.getMessage()));
        }
    }

}




