package co.ke.emtechhousee.emtr.Utils.ReconMgt.Controller;

import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Date;

@Slf4j
@AllArgsConstructor
@CrossOrigin
@RestController
@RequestMapping("/api/v1/recon-management")
@Tag(name = "ReconManagement Endpoints")
public class ReconMgtController {
    private final ReconMgtService reconMgtService;
    @GetMapping("/recon-mgt-records")
    public ResponseEntity<?> fetchReconMgtRecordsByModuleId(
            @RequestParam(value = "moduleTypeId", required = false) Long moduleTypeId,
            @RequestParam(value = "sessionId", required = false) Long sessionId,
            @RequestParam(value = "reconDate", required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam("page") int page,
            @RequestParam("size") int size
    ) {
        try {
            return reconMgtService.fetchAllReconMgtRecords(moduleTypeId, sessionId, reconDate, page, size);
        }  catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(EntityResponse.builder()
                            .message("Error fetching recon management records.")
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build());
        }
    }

    @GetMapping("/latest-successful-recon-date")
    public ResponseEntity<?> fetchLatestSuccessfulReconDate(
            @RequestParam("moduleTypeId") Long moduleTypeId,
            @RequestParam(value = "sessionId", required = false) Long sessionId
    ) {
        try {
            return reconMgtService.fetchLatestSuccessfulReconDate(moduleTypeId, sessionId);
        } catch (Exception e) {
            log.info("Error {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(EntityResponse.builder()
                            .message("Error fetching latest successful recon date.")
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build());
        }
    }

    @GetMapping("/latest-successful-recon-date/initiation")
    public ResponseEntity<?> fetchLatestSuccessfulReconDateForInitiation(
            @RequestParam("moduleTypeId") Long moduleTypeId,
            @RequestParam(value = "sessionId", required = false) Long sessionId
    ) {
        try {
            return reconMgtService.fetchLatestSuccessfulReconDate(moduleTypeId, sessionId);
        } catch (Exception e) {
            log.error("Error fetching latest completed recon date for initiation: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(EntityResponse.builder()
                            .message("Error fetching latest completed recon date for initiation.")
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build());
        }
    }

    @GetMapping("/latest-successful-recons")
    public ResponseEntity<?> fetchLatestSuccessfulRecons(
            @RequestParam("moduleTypeId") Long moduleTypeId,
            @RequestParam(value = "limit", defaultValue = "5") int limit
    ) {
        try {
            return ResponseEntity.ok(reconMgtService.fetchLatestSuccessfulReconMgtData(moduleTypeId, limit));
        } catch (Exception e) {
            log.error("Error fetching latest successful recons: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(EntityResponse.builder()
                            .message("Error fetching latest successful recons.")
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build());
        }
    }

    @GetMapping("/recon-mgt-records/search")
    public ResponseEntity<?> searchReconMgtRecords(
            @RequestParam(value = "query", required = false) String query,
            @RequestParam(value = "moduleTypeId", required = false) Long moduleTypeId,
            @RequestParam(value = "sessionId", required = false) Long sessionId,
            @RequestParam(value = "reconDate", required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam("page") int page,
            @RequestParam("size") int size
    ) {
        try {
            return reconMgtService.searchReconMgtRecords(query, moduleTypeId, sessionId, reconDate, page, size);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(EntityResponse.builder()
                            .message("Error searching recon management records.")
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build());
        }
    }
}
