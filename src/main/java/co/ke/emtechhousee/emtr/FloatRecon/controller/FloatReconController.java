package co.ke.emtechhousee.emtr.FloatRecon.controller;

import co.ke.emtechhousee.emtr.FloatRecon.dto.BranchConfigDTO;
import co.ke.emtechhousee.emtr.FloatRecon.service.FloatReconExportService;
import co.ke.emtechhousee.emtr.FloatRecon.service.FloatReconService;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * REST controller for Float Reconciliation configuration and results.
 *
 * Float reconciliation is triggered via the normal recon endpoint:
 *   POST /api/v1/recon/init  (same as every other module)
 *
 * Analytics (summary, transactions, downloads) are served by the shared
 * DynamicAnalyticsController at /api/v1/analytics/* — it auto-routes to
 * float-specific logic when the moduleId belongs to a FLOAT module.
 *
 * Endpoints:
 *   POST   /api/v1/float-recon/branch-config         - create branch config
 *   PUT    /api/v1/float-recon/branch-config/{id}    - update branch config
 *   DELETE /api/v1/float-recon/branch-config/{id}    - delete branch config
 *   GET    /api/v1/float-recon/branch-config         - list branch configs (paged)
 *   GET    /api/v1/float-recon/records               - query saved recon results
 *   GET    /api/v1/float-recon/download              - branded reconciliation Excel
 */
@Slf4j
@RequiredArgsConstructor
@RestController
@RequestMapping("api/v1/float-recon")
@CrossOrigin
public class FloatReconController {

    private final FloatReconService       floatReconService;
    private final FloatReconExportService exportService;
    private final ModuleTypeRepo          moduleTypeRepo;

    // ── Get Float Module by ReconType ─────────────────────────────────────
    
    /**
     * Returns the FLOAT module regardless of its name.
     * This is the reliable way to get the Float module ID for branch config operations.
     */
    @GetMapping("/module")
    public ResponseEntity<?> getFloatModule() {
        try {
            Optional<ModuleType> floatModule = moduleTypeRepo.findFirstByReconType(ReconType.FLOAT);
            
            if (floatModule.isEmpty()) {
                return ResponseEntity.badRequest().body(EntityResponse.builder()
                        .message("FLOAT module not found. Please configure a module with ReconType=FLOAT.")
                        .statusCode(404)
                        .build());
            }
            
            ModuleType module = floatModule.get();
            Map<String, Object> result = new HashMap<>();
            result.put("id", module.getId());
            result.put("moduleName", module.getModuleName());
            result.put("reconType", module.getReconType().name());
            result.put("status", module.getStatus());
            
            return ResponseEntity.ok(EntityResponse.builder()
                    .message("Float module found")
                    .statusCode(200)
                    .entity(result)
                    .build());
        } catch (Exception e) {
            log.error("[FloatRecon] Error fetching Float module: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .message("Error: " + e.getMessage())
                    .statusCode(400)
                    .build());
        }
    }

    // ── Branch Config CRUD ────────────────────────────────────────────────

    @PostMapping("/branch-config")
    public ResponseEntity<?> createBranchConfig(@Valid @RequestBody BranchConfigDTO dto) {
        try {
            return floatReconService.saveBranchConfig(dto);
        } catch (Exception e) {
            log.error("[FloatRecon] Error saving branch config: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .message("Error: " + e.getMessage()).statusCode(400).build());
        }
    }

    @PutMapping("/branch-config/{id}")
    public ResponseEntity<?> updateBranchConfig(@PathVariable Long id,
                                                @Valid @RequestBody BranchConfigDTO dto) {
        try {
            return floatReconService.updateBranchConfig(id, dto);
        } catch (Exception e) {
            log.error("[FloatRecon] Error updating branch config {}: {}", id, e.getMessage(), e);
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .message("Error: " + e.getMessage()).statusCode(400).build());
        }
    }

    @DeleteMapping("/branch-config/{id}")
    public ResponseEntity<?> deleteBranchConfig(@PathVariable Long id) {
        try {
            return floatReconService.deleteBranchConfig(id);
        } catch (Exception e) {
            log.error("[FloatRecon] Error deleting branch config {}: {}", id, e.getMessage(), e);
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .message("Error: " + e.getMessage()).statusCode(400).build());
        }
    }

    @GetMapping("/branch-config")
    public ResponseEntity<?> getBranchConfigs(
            @RequestParam Long moduleTypeId,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        try {
            Pageable pageable = PageRequest.of(page, size);
            String normalizedSearch = (search == null || search.isBlank()) ? null : search;
            return floatReconService.getBranchConfigs(moduleTypeId, normalizedSearch, pageable);
        } catch (Exception e) {
            log.error("[FloatRecon] Error fetching branch configs: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .message("Error: " + e.getMessage()).statusCode(400).build());
        }
    }

    @GetMapping("/branch-config/{id}")
    public ResponseEntity<?> getBranchConfigById(@PathVariable Long id) {
        try {
            return floatReconService.getBranchConfigById(id);
        } catch (Exception e) {
            log.error("[FloatRecon] Error fetching branch config {}: {}", id, e.getMessage(), e);
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .message("Error: " + e.getMessage()).statusCode(400).build());
        }
    }

    // ── Float Recon Results ───────────────────────────────────────────────

    @GetMapping("/records")
    public ResponseEntity<?> getReconRecords(
            @RequestParam Long moduleTypeId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            return floatReconService.getReconRecords(moduleTypeId, reconDate, status, pageable);
        } catch (Exception e) {
            log.error("[FloatRecon] Error fetching recon records: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .message("Error: " + e.getMessage()).statusCode(400).build());
        }
    }

    // ── Branded Excel Export ──────────────────────────────────────────────

    @GetMapping("/download")
    public ResponseEntity<byte[]> downloadFloatReconReport(
            @RequestParam Long moduleTypeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) Date reconDate) {

        log.info("[FloatExport] Download request — moduleTypeId={}, reconDate={}", moduleTypeId, reconDate);

        try {
            byte[] excelBytes = exportService.generateExport(moduleTypeId, reconDate);

            String dateTag  = new SimpleDateFormat("yyyyMMdd").format(reconDate);
            String filename = "float_recon_" + dateTag + ".xlsx";

            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + filename + "\"")
                    .contentType(MediaType.parseMediaType(
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    .contentLength(excelBytes.length)
                    .body(excelBytes);

        } catch (Exception e) {
            log.error("[FloatExport] Failed to generate export for moduleTypeId={}, reconDate={}: {}",
                    moduleTypeId, reconDate, e.getMessage(), e);
            return ResponseEntity.internalServerError().build();
        }
    }
}
