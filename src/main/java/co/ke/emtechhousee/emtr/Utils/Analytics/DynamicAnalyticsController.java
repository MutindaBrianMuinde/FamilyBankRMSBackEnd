package co.ke.emtechhousee.emtr.Utils.Analytics;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.EntityResponse;
import co.ke.emtechhousee.emtr.FloatRecon.service.FloatReconService;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;

@CrossOrigin
@RestController
@RequestMapping("/api/v1/analytics")
@Slf4j
public class DynamicAnalyticsController {

    @Autowired
    private DynamicAnalyticsService analyticsService;

    @Autowired
    private FloatReconService floatReconService;

    @Autowired
    private ModuleTypeRepo moduleTypeRepo;

    // ── Helper ────────────────────────────────────────────────────────────

    private boolean isFloatModule(Long moduleId) {
        if (moduleId == null) return false;
        return moduleTypeRepo.findById(moduleId)
                .map(m -> ReconType.FLOAT == m.getReconType())
                .orElse(false);
    }


    @GetMapping("/branch/counts")
    public ResponseEntity<?> getBranchRecordCounts(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) String status) {
        try {
            EntityResponse response = analyticsService.getBranchRecordCounts(date, moduleId, glMaintenanceId, sessionId, status);
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting branch record counts: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving branch record counts: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/branch/summary")
    public ResponseEntity<?> getBranchAnalyticsSummary(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) String branchCode,
            @RequestParam(required = false) String currencyCode) {
        try {
            EntityResponse response = analyticsService.getBranchAnalyticsSummary(date, moduleId, glMaintenanceId, sessionId, branchCode, currencyCode);
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting branch analytics summary: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving branch analytics: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/summary")
    public ResponseEntity<?> getAnalyticsSummary(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date endDate,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) String branchCode,
            @RequestParam(required = false) String currencyCode) {
        try {
            EntityResponse response = isFloatModule(moduleId)
                    ? floatReconService.getFloatAnalyticsSummary(moduleId, date)
                    : analyticsService.getAnalyticsSummary(date, endDate, moduleId, glMaintenanceId, sessionId);
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting analytics summary: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving analytics: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }


    /**
     * get module analytics trend over the last N days
     * */
    @GetMapping("/module-trend")
    public ResponseEntity<EntityResponse<Map<String, Object>>> getModuleAnalyticsTrend(
            @RequestParam Long moduleId,
            @RequestParam(defaultValue = "7") int days,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date date) {

        try {
            EntityResponse<Map<String, Object>> response =
                    analyticsService.getModuleAnalyticsTrend(moduleId, days, date);

            return ResponseEntity
                    .status(response.getStatusCode())
                    .body(response);

        } catch (Exception e) {
            log.error("Error getting module analytics trend: {}", e.getMessage(), e);

            EntityResponse<Map<String, Object>> errorResponse = new EntityResponse<>();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving module analytics trend: " + e.getMessage());

            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(errorResponse);
        }
    }

    @GetMapping("/module-trend/export")
    public ResponseEntity<?> exportModuleAnalyticsTrend(
            @RequestParam Long moduleId,
            @RequestParam(defaultValue = "7") int days,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam String format) {
        try {
            byte[] bytes = analyticsService.exportModuleAnalyticsTrend(moduleId, days, date, format);
            String datePart = new SimpleDateFormat("ddMMyyyy").format(date != null ? date : new Date());

            if ("pdf".equalsIgnoreCase(format)) {
                String filename = "Module_Status_Trend_" + datePart + ".pdf";
                return ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                ContentDisposition.attachment().filename(filename).build().toString())
                        .contentType(MediaType.APPLICATION_PDF)
                        .contentLength(bytes.length)
                        .body(bytes);
            } else {
                String filename = "Module_Status_Trend_" + datePart + ".xlsx";
                return ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                ContentDisposition.attachment().filename(filename).build().toString())
                        .contentType(MediaType.parseMediaType(
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                        .contentLength(bytes.length)
                        .body(bytes);
            }
        } catch (Exception e) {
            log.error("Error exporting module analytics trend: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error generating report: " + e.getMessage());
        }
    }

    /** ── Transactions by status ────────────────────────────────────────────
     * For FLOAT modules the "status" maps to reconStatus in float_core_record.
     * The source param determines CORE vs THIRDPARTY; if absent → core by default.
     **/
    @GetMapping("/branch/transactions")
    public ResponseEntity<?> getBranchTransactionsByStatus(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam String branchCode,
            @RequestParam(required = false, defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            EntityResponse response = analyticsService.getBranchTransactionsByStatus(date, moduleId, glMaintenanceId, sessionId, status, branchCode, pageable);
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting branch transactions: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving branch transactions: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/transactions")
    public ResponseEntity<?> getTransactionsByStatus(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date endDate,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false, defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            // For FLOAT: no source filter → returns both SOURCE and DESTINATION combined
            EntityResponse response = isFloatModule(moduleId)
                    ? floatReconService.getFloatRecordsByStatus(moduleId, date, status, null, pageable)
                    : analyticsService.getTransactionsByStatus(date, endDate, moduleId, glMaintenanceId, sessionId, status, pageable);
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting transactions: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving transactions: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }


    /**
     * Transactions by status and source.
     */
    @GetMapping("/branch/transactions/by-source")
    public ResponseEntity<?> getBranchTransactionsByStatusAndSource(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam String branchCode,
            @RequestParam(required = false, defaultValue = "ALL") String status,
            @RequestParam SourceType sourceType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            EntityResponse response = analyticsService.getBranchTransactionsByStatusAndSource(date, moduleId, glMaintenanceId, sessionId, status, sourceType, branchCode, pageable);
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting branch transactions by source: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving branch transactions: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/transactions/by-source")
    public ResponseEntity<?> getTransactionsByStatusAndSource(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false, defaultValue = "ALL") String status,
            @RequestParam SourceType sourceType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            EntityResponse response = isFloatModule(moduleId)
                    ? floatReconService.getFloatRecordsByStatus(moduleId, date, status, sourceType, pageable)
                    : analyticsService.getTransactionsByStatusAndSource(date, moduleId, glMaintenanceId, sessionId, status, sourceType, pageable);
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting transactions: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving transactions: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }


    /**
     * Excel download.
     */
    @GetMapping("/download/excel")
    public ResponseEntity<?> downloadExcelReport(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) String branchCode,
            @RequestParam String status) {
        try {
            if (isFloatModule(moduleId)) {
                byte[] excelData = floatReconService.generateFloatAnalyticsExcel(moduleId, date, status);
                String dateTag  = new SimpleDateFormat("yyyyMMdd").format(date);
                String filename = "float_analytics_" + status.toLowerCase() + "_" + dateTag + ".xlsx";
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
                headers.setContentDispositionFormData("attachment", filename);
                return new ResponseEntity<>(excelData, headers, HttpStatus.OK);
            }
            byte[] excelData = analyticsService.generateExcelReport(date, moduleId, glMaintenanceId, sessionId, status, branchCode);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
            headers.setContentDispositionFormData("attachment",
                    String.format("transactions_%s_%s.xlsx", status, date));
            return new ResponseEntity<>(excelData, headers, HttpStatus.OK);
        } catch (Exception e) {
            log.error("Error generating Excel report: {}", e.getMessage(), e);
            return new ResponseEntity<>("Error generating report: " + e.getMessage(),
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }
    /**
     * Search transactions.
     */
    @GetMapping("/branch/transactions/search")
    public ResponseEntity<EntityResponse<?>> searchBranchTransactions(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam String branchCode,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(required = false) SourceType source,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            EntityResponse<?> response = analyticsService.searchBranchTransactions(
                    date, moduleId, glMaintenanceId, sessionId, status, source, branchCode, search, pageable);
            return ResponseEntity.status(HttpStatus.valueOf(response.getStatusCode())).body(response);
        } catch (Exception e) {
            log.error("Error searching branch transactions", e);
            EntityResponse<Object> errorResponse = new EntityResponse<>();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error searching branch transactions.");
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    @GetMapping("/transactions/search")
    public ResponseEntity<EntityResponse<?>> searchTransactions(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(required = false) SourceType source,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            if (isFloatModule(moduleId)) {
                EntityResponse response =
                        floatReconService.getFloatRecordsByStatus(moduleId, date, status, source, pageable);
                return ResponseEntity.status(HttpStatus.valueOf(response.getStatusCode())).body(response);
            }
            EntityResponse<?> response = analyticsService.searchTransactions(
                    date, moduleId, glMaintenanceId, sessionId, status, source, search, pageable);
            return ResponseEntity.status(HttpStatus.valueOf(response.getStatusCode())).body(response);
        } catch (Exception e) {
            log.error("Error searching transactions", e);
            EntityResponse<Object> errorResponse = new EntityResponse<>();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error searching transactions.");
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }
}
