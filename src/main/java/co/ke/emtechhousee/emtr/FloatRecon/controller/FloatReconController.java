package co.ke.emtechhousee.emtr.FloatRecon.controller;

import co.ke.emtechhousee.emtr.FloatRecon.dto.BranchConfigDTO;
import co.ke.emtechhousee.emtr.FloatRecon.service.FloatReconExportService;
import co.ke.emtechhousee.emtr.FloatRecon.service.FloatReconService;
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
