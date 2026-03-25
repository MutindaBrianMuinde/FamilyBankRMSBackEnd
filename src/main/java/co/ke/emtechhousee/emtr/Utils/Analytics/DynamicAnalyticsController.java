package co.ke.emtechhousee.emtr.Utils.Analytics;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.EntityResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Date;

@CrossOrigin
@RestController
@RequestMapping("/api/v1/analytics")
@Slf4j
public class DynamicAnalyticsController {

    @Autowired
    private DynamicAnalyticsService analyticsService;


    /**
     * Summary endpoint.
     * - moduleId (optional): if omitted → aggregate totals across ALL modules.
     * - glMaintenanceId (optional): if provided → per-GL breakdown (overrides moduleId aggregation).
     * - sessionId (optional): if provided → filter by that module session; otherwise all sessions.
     */
    @GetMapping("/summary")
    public ResponseEntity<?> getAnalyticsSummary(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId) {
        try {
            EntityResponse response = analyticsService.getAnalyticsSummary(date, moduleId, glMaintenanceId, sessionId);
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
     * Transactions by status.
     * - moduleId (optional): if omitted → all modules combined.
     * - glMaintenanceId (optional): if provided → filter to that specific GL only.
     * - sessionId (optional): if provided → filter by session.
     */
    @GetMapping("/transactions")
    public ResponseEntity<?> getTransactionsByStatus(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            EntityResponse response = analyticsService.getTransactionsByStatus(
                    date, moduleId, glMaintenanceId, sessionId, status, pageable);
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting transactions: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving transactions: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/transactions/by-source")
    public ResponseEntity<?> getTransactionsByStatusAndSource(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam String status,
            @RequestParam SourceType sourceType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            EntityResponse response = analyticsService.getTransactionsByStatusAndSource(
                    date, moduleId, glMaintenanceId, sessionId, status, sourceType, pageable);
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
     * - moduleId (optional): if omitted → all modules.
     * - glMaintenanceId (optional): if provided → only that GL.
     * - sessionId (optional): if provided → filter by session.
     */
    @GetMapping("/download/excel")
    public ResponseEntity<?> downloadExcelReport(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam String status) {
        try {
            byte[] excelData = analyticsService.generateExcelReport(date, moduleId, glMaintenanceId, sessionId, status);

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
     * - moduleId (optional): if omitted → all modules combined.
     * - glMaintenanceId (optional): if provided → only that GL.
     * - sessionId (optional): if provided → filter by session.
     */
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