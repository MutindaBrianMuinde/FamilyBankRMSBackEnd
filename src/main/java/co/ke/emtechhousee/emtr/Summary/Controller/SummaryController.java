package co.ke.emtechhousee.emtr.Summary.Controller;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconRequestDto;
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

@Slf4j
@RequiredArgsConstructor
@RequestMapping("api/v1/summary")
@RestController
@CrossOrigin
public class SummaryController {
    private final SummaryService summaryService;
    private final ModuleTypeRepo moduleTypeRepo;
    private final SummaryConfigService summaryConfigService;

    @GetMapping("/get-summary-file")
    public ResponseEntity<?> geSummaryFile(
            @RequestParam("reconDate")
            @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam("moduleTypeId") Long moduleTypeId,
            @RequestParam(value = "sessionId", required = false) Long sessionId) {
        try {

            String moduleName = moduleTypeRepo.findById(moduleTypeId).map(ModuleType::getModuleName).orElse("UnknownModule");
            byte[] excelData = summaryService.generateSummaryExcel(reconDate, moduleTypeId, moduleName, sessionId);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
            headers.setContentDispositionFormData("attachment",
                    String.format("Summary_%tF_Module_%s.xlsx", reconDate, moduleName));

            return new ResponseEntity<>(excelData, headers, HttpStatus.OK);

        } catch (Exception e) {
            log.info("Error generating summary file: {}", e.getMessage());
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(null);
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
