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


    @GetMapping("/summary")
    public ResponseEntity<?> getAnalyticsSummary(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam Long moduleId) {
        try {
            EntityResponse response = analyticsService.getAnalyticsSummary(date, moduleId);
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting analytics summary: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving analytics: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }


    @GetMapping("/transactions")
    public ResponseEntity<?> getTransactionsByStatus(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam Long moduleId,
            @RequestParam String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            EntityResponse response = analyticsService.getTransactionsByStatus(
                    date, moduleId, status, pageable);
            log.error("response {}", response);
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
            @RequestParam Long moduleId,
            @RequestParam String status,
            @RequestParam SourceType sourceType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            EntityResponse response = analyticsService.getTransactionsByStatusAndSource(date, moduleId, status, sourceType, pageable);
            log.error("response {}", response);
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting transactions: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving transactions: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/download/excel")
    public ResponseEntity<?> downloadExcelReport(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam Long moduleId,
            @RequestParam String status) {
        try {
            byte[] excelData = analyticsService.generateExcelReport(date, moduleId, status);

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


    @GetMapping("/transactions/search")
    public ResponseEntity<EntityResponse<?>> searchTransactions(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam Long moduleId,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(required = false) SourceType source,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        try {
            Pageable pageable = PageRequest.of(page, size);

            EntityResponse<?> response = analyticsService.searchTransactions(date, moduleId, status, source, search, pageable);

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