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
import org.jetbrains.annotations.NotNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Date;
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
            @RequestParam(value = "branchCode", required = false) String branchCode) {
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
            byte[] excelData = glMaintenanceId != null
                    ? summaryService.generateSummaryExcelForGl(reconDate, resolvedModuleTypeId, moduleName, glMaintenanceId, sessionId, branchCode)
                    : summaryService.generateSummaryExcel(reconDate, resolvedModuleTypeId, moduleName, sessionId, branchCode);
            HttpHeaders headers = getHttpHeaders(reconDate, branchCode, moduleName);

            return new ResponseEntity<>(excelData, headers, HttpStatus.OK);

        } catch (Exception e) {
            log.error("Error generating summary file", e);
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(null);
        }
    }

    private static @NotNull HttpHeaders getHttpHeaders(Date reconDate, String branchCode, String moduleName) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        String fileName;

        if (branchCode != null && !branchCode.trim().isEmpty()) {
            fileName = String.format(
                    "branch_%s_Summary_%tF_Module_%s.xlsx",
                    branchCode,
                    reconDate,
                    moduleName
            );
        } else {
            fileName = String.format(
                    "Summary_%tF_Module_%s.xlsx",
                    reconDate,
                    moduleName
            );
        }
        headers.setContentDispositionFormData("attachment", fileName);
        return headers;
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
