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
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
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
    public ResponseEntity<StreamingResponseBody> geSummaryFile(
            @RequestParam("reconDate")
            @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam(value = "moduleTypeId", required = false) Long moduleTypeId,
            @RequestParam(value = "glMaintenanceId", required = false) Long glMaintenanceId,
            @RequestParam(value = "sessionId", required = false) Long sessionId,
            @RequestParam(value = "branchCode", required = false) String branchCode,
            @RequestParam(value = "layout", defaultValue = "accumulated") String layout,
            @RequestParam(value = "startDate", required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd") Date startDate) {
                Long resolvedModuleTypeId;
                String moduleName;
                boolean perGlSheets;
                String fileName;
                try {
                    resolvedModuleTypeId = moduleTypeId;
                    moduleName = "UnknownModule";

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
                    perGlSheets = glMaintenanceId == null && "per_gl".equalsIgnoreCase(layout);

                    String namePrefix = perGlSheets ? "Summary_PerGL" : "Summary";
                    if (branchCode != null && !branchCode.trim().isEmpty()) {
                        fileName = String.format("branch_%s_%s_%tF_Module_%s.xlsx", branchCode, namePrefix, reconDate, moduleName);
                    } else {
                        fileName = String.format("%s_%tF_Module_%s.xlsx", namePrefix, reconDate, moduleName);
                    }
        } catch (Exception e) {
            log.info("Error preparing summary file request: {}", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(null);
        }

        final Long finalModuleTypeId = resolvedModuleTypeId;
        final String finalModuleName = moduleName;
        final boolean finalPerGlSheets = perGlSheets;

        StreamingResponseBody streamingBody = outputStream -> {
            try {
                if (glMaintenanceId != null) {
                    summaryService.generateSummaryExcelForGl(reconDate, finalModuleTypeId, finalModuleName, glMaintenanceId, sessionId, branchCode, outputStream);
                } else if (finalPerGlSheets) {
                    summaryService.generateSummaryExcelPerGlSheets(reconDate, finalModuleTypeId, finalModuleName, sessionId, branchCode, outputStream);
                } else {
                    summaryService.generateSummaryExcel(reconDate, finalModuleTypeId, finalModuleName, sessionId, branchCode, startDate, outputStream);
                }
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                log.error("Error generating summary file during streaming: {}", e.getMessage(), e);
                throw new IOException("Failed to generate summary file: " + e.getMessage(), e);
            }
        };

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.setContentDispositionFormData("attachment", fileName);

        return new ResponseEntity<>(streamingBody, headers, HttpStatus.OK);
    }

    /**
     * Lightweight JSON preview of the configured calculation values (label + value per GL),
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
