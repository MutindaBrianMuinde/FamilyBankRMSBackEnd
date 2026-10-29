package co.ke.emtechhousee.emtr.Management.Controller;

import co.ke.emtechhousee.emtr.Management.DTO.ModuleInitiationStatusDTO;
import co.ke.emtechhousee.emtr.Management.Service.ManagementService;
import co.ke.emtechhousee.emtr.Management.Service.ModulesReportExcelGenerator;
import co.ke.emtechhousee.emtr.Management.Service.ModulesReportPdfGenerator;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;

@Slf4j
@RequiredArgsConstructor
@RestController
@RequestMapping("api/v1/management-reports")
@CrossOrigin
public class ManagementController {

    private final ManagementService managementService;
    private final ModulesReportPdfGenerator modulesReportPdfGenerator;
    private final ModulesReportExcelGenerator modulesReportExcelGenerator;

    @GetMapping("/modules-by-initiation-status")
    public ResponseEntity<?> getModulesByInitiationStatus(
            @RequestParam("reconDate") @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam("initiated") boolean initiated
    ) {
        try {
            return ResponseEntity.ok(managementService.getModulesByInitiationStatus(reconDate, initiated));
        } catch (Exception e) {
            log.error("Error fetching modules by initiation status: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(EntityResponse.builder()
                            .message("Error fetching modules by initiation status.")
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build());
        }
    }

    @GetMapping("/initiation-trend")
    public ResponseEntity<?> getInitiationTrend(
            @RequestParam("reconDate") @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate
    ) {
        try {
            return ResponseEntity.ok(managementService.getInitiationTrend(reconDate));
        } catch (Exception e) {
            log.error("Error fetching initiation trend: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(EntityResponse.builder()
                            .message("Error fetching initiation trend.")
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build());
        }
    }

    @GetMapping("/export")
    public ResponseEntity<?> exportModulesReport(
            @RequestParam("reconDate") @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam("format") String format
    ) {
        try {
            List<ModuleInitiationStatusDTO> initiated = managementService.getModulesByInitiationStatus(reconDate, true);
            List<ModuleInitiationStatusDTO> notInitiated = managementService.getModulesByInitiationStatus(reconDate, false);
            LocalDate localReconDate = reconDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            String datePart = localReconDate.format(DateTimeFormatter.ofPattern("ddMMyyyy"));

            if ("pdf".equalsIgnoreCase(format)) {
                byte[] pdfBytes = modulesReportPdfGenerator.generate(initiated, notInitiated, localReconDate);
                String filename = "Module_Initiation_Report_" + datePart + ".pdf";
                return ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                ContentDisposition.attachment().filename(filename).build().toString())
                        .contentType(MediaType.APPLICATION_PDF)
                        .contentLength(pdfBytes.length)
                        .body(pdfBytes);
            } else if ("excel".equalsIgnoreCase(format)) {
                byte[] excelBytes = modulesReportExcelGenerator.generate(initiated, notInitiated, localReconDate);
                String filename = "Module_Initiation_Report_" + datePart + ".xlsx";
                return ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                ContentDisposition.attachment().filename(filename).build().toString())
                        .contentType(MediaType.parseMediaType(
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                        .contentLength(excelBytes.length)
                        .body(excelBytes);
            }

            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(EntityResponse.builder()
                            .message("Invalid format '" + format + "' — expected 'pdf' or 'excel'.")
                            .statusCode(HttpStatus.BAD_REQUEST.value())
                            .build());
        } catch (Exception e) {
            log.error("Error generating modules report: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(EntityResponse.builder()
                            .message("Error generating modules report.")
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build());
        }
    }
}
