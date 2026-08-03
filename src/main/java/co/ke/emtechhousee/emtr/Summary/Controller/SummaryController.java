package co.ke.emtechhousee.emtr.Summary.Controller;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Summary.DTO.SummaryConfigCreateRequest;
import co.ke.emtechhousee.emtr.Summary.DTO.SummaryConfigUpdateRequest;
import co.ke.emtechhousee.emtr.Summary.Service.SummaryConfigService;
import co.ke.emtechhousee.emtr.Summary.Service.SummaryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Slf4j
@RequiredArgsConstructor
@RequestMapping("api/v1/summary")
@RestController
@CrossOrigin
public class SummaryController {
    private final SummaryService summaryService;
    private final ModuleTypeRepo moduleTypeRepo;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final SummaryConfigService summaryConfigService;

    @GetMapping("/get-summary-file")
    public ResponseEntity<?> geSummaryFile(
            @RequestParam("reconDate")
            @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam(value = "moduleTypeId", required = false) Long moduleTypeId,
            @RequestParam(value = "glMaintenanceId", required = false) Long glMaintenanceId,
            @RequestParam(value = "sessionId", required = false) Long sessionId,
            @RequestParam(value = "branchCode", required = false) String branchCode,
            // Only meaningful when glMaintenanceId is absent (module-level, multi-GL download):
            // "accumulated" (default) — every GL as a column in one shared sheet.
            // "per_gl" — one sheet per GL, each formatted like the single-GL export.
            @RequestParam(value = "layout", defaultValue = "accumulated") String layout,
            // Optional: only used by a module's configured, enabled "movement breakdown"
            // section (credit amortization) to know the start of the range — reconDate is
            // still the end of that range, and every other section on the report is
            // unaffected. Currently only wired into the "accumulated" (non-per-GL) layout.
            @RequestParam(value = "startDate", required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd") Date startDate) {
        try {

            Long resolvedModuleTypeId = moduleTypeId;
            String moduleName = "UnknownModule";

            if (resolvedModuleTypeId == null && glMaintenanceId != null) {
                GlMaintenance gl = glMaintenanceRepository.findById(glMaintenanceId).orElse(null);
                if (gl != null && gl.getModuleType() != null) {
                    resolvedModuleTypeId = gl.getModuleType().getId();
                    moduleName = gl.getModuleType().getModuleName();
                }
            }

            if (resolvedModuleTypeId != null) {
                moduleName = moduleTypeRepo.findById(resolvedModuleTypeId).map(ModuleType::getModuleName).orElse(moduleName);
            }
            boolean perGlSheets = glMaintenanceId == null && "per_gl".equalsIgnoreCase(layout);
            byte[] excelData;
            if (glMaintenanceId != null) {
                excelData = summaryService.generateSummaryExcelForGl(reconDate, resolvedModuleTypeId, moduleName, glMaintenanceId, sessionId, branchCode);
            } else if (perGlSheets) {
                excelData = summaryService.generateSummaryExcelPerGlSheets(reconDate, resolvedModuleTypeId, moduleName, sessionId, branchCode);
            } else {
                excelData = summaryService.generateSummaryExcel(reconDate, resolvedModuleTypeId, moduleName, sessionId, branchCode, startDate);
            }
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
            String fileName;
            log.info("BRANCH {}",branchCode);

            String namePrefix = perGlSheets ? "Summary_PerGL" : "Summary";
            if (branchCode != null && !branchCode.trim().isEmpty()) {
                fileName = String.format(
                        "branch_%s_%s_%tF_Module_%s.xlsx",
                        branchCode,
                        namePrefix,
                        reconDate,
                        moduleName
                );
            } else {
                fileName = String.format(
                        "%s_%tF_Module_%s.xlsx",
                        namePrefix,
                        reconDate,
                        moduleName
                );
            }
            headers.setContentDispositionFormData("attachment", fileName);

            return new ResponseEntity<>(excelData, headers, HttpStatus.OK);

        } catch (Exception e) {
            log.info("Error generating summary file: {}", e);
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(null);
        }
    }

    /**
     * Lightweight JSON preview of the configured calculation values (label + value per GL),
     * skipping section sub-tables — lets the frontend show a "does this look right" preview
     * before generating/downloading the full report. Only supported for summary configs on the
     * newer worksheet-ordered layout; returns 422 for configs still on the legacy matrix layout.
     */
    @GetMapping("/preview-values")
    public ResponseEntity<?> getSummaryPreviewValues(
            @RequestParam("reconDate")
            @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam(value = "moduleTypeId", required = false) Long moduleTypeId,
            @RequestParam(value = "glMaintenanceId", required = false) Long glMaintenanceId,
            @RequestParam(value = "sessionId", required = false) Long sessionId,
            @RequestParam(value = "branchCode", required = false) String branchCode) {
        try {
            Long resolvedModuleTypeId = moduleTypeId;

            if (resolvedModuleTypeId == null && glMaintenanceId != null) {
                GlMaintenance gl = glMaintenanceRepository.findById(glMaintenanceId).orElse(null);
                if (gl != null && gl.getModuleType() != null) {
                    resolvedModuleTypeId = gl.getModuleType().getId();
                }
            }

            List<SummaryService.SummaryPreviewRow> rows = summaryService.getSummaryPreviewValues(
                    reconDate, resolvedModuleTypeId, glMaintenanceId, sessionId, branchCode);

            return ResponseEntity.ok(rows);
        } catch (IllegalStateException e) {
            return ResponseEntity
                    .status(HttpStatus.UNPROCESSABLE_ENTITY)
                    .body(e.getMessage());
        } catch (Exception e) {
            log.error("Error generating summary preview: {}", e.getMessage(), e);
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(e.getMessage());
        }
    }

    @PostMapping("/config")
    public ResponseEntity<?> create(@RequestBody SummaryConfigCreateRequest request) {
        try {
            return summaryConfigService.create(request);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(e.getMessage());
        }
    }

    @GetMapping("/config")
    public ResponseEntity<?> getAll() {
        try {
            return summaryConfigService.getAll();
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(e.getMessage());
        }
    }

    @PutMapping("/config/{id}")
    public ResponseEntity<?> updateConfig(@PathVariable Long id, @RequestBody SummaryConfigUpdateRequest request) {
        try {
            return summaryConfigService.updateConfig(id, request);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(e.getMessage());
        }
    }

    @DeleteMapping("/config/{id}")
    public ResponseEntity<?> deleteConfig(@PathVariable Long id) {
        try {
            return summaryConfigService.deleteConfig(id);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(e.getMessage());
        }
    }

    @GetMapping("/config/{id}")
    public ResponseEntity<?> getById(@PathVariable Long id) {
        try {
            return summaryConfigService.getById(id);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(e.getMessage());
        }
    }

}
