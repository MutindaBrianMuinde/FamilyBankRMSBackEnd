package co.ke.emtechhousee.emtr.ManualExecution.Controller;

import co.ke.emtechhousee.emtr.ManualExecution.DTO.ManualMatchRequestDTO;
import co.ke.emtechhousee.emtr.ManualExecution.DTO.TransactionMatchPairDTO;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchReviewDTO;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchStatus;
import co.ke.emtechhousee.emtr.ManualExecution.Services.ManualExecutionService;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RequiredArgsConstructor
@RequestMapping("api/v1/manual-execution")
@RestController
@CrossOrigin
public class ManualExecutionController {
    private final ManualExecutionService manualExecutionService;

    @GetMapping("/transactions/")
    public ResponseEntity<EntityResponse<?>> getTransactionsForManualMatching(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glMaintenanceId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sortFields,
            @RequestParam(required = false) String sortDirection,
            @RequestParam(required = false) String searchTerm
    ) {
        try {
            Pageable pageable = PageRequest.of(page, size);

            EntityResponse<?> response =
                    manualExecutionService.getTransactionsForManualMatching(
                            reconDate, moduleId, glMaintenanceId, sessionId, pageable, sortFields, sortDirection, searchTerm
                    );

            return ResponseEntity
                    .status(HttpStatus.valueOf(response.getStatusCode()))
                    .body(response);

        } catch (Exception e) {
            log.error("Error getting transactions: {}", e.getMessage(), e);
            throw new RuntimeException("Error retrieving transactions.", e);
        }
    }
    @PostMapping("/manual-match")
    public ResponseEntity<?> createManualMatch(@RequestBody @Valid ManualMatchRequestDTO request) {
        try {
            manualExecutionService.createManualMatchRequest(request);
            EntityResponse<Object> successResponse = EntityResponse.builder()
                    .message("Manual match request created successfully")
                    .statusCode(200)
                    .reconStatus(true)
                    .build();

            return ResponseEntity.ok(successResponse);

        } catch (Exception e) {
            log.error("Error creating manual match request: {}", e.getMessage(), e);

            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .message("Error: " + e.getMessage())
                    .statusCode(400)
                    .reconStatus(false)
                    .build();

            return ResponseEntity.badRequest().body(errorResponse);
        }
    }

    @GetMapping("/manual-match/batch/{batchId}")
    public ResponseEntity<?> getManualMatchBatchTransactions(@PathVariable String batchId) {
        try {
            EntityResponse<?> response = manualExecutionService.getTransactionsByBatchId(batchId);
            return ResponseEntity
                    .status(HttpStatus.valueOf(response.getStatusCode()))
                    .body(response);
        } catch (Exception e) {
            log.error("Error fetching manual match batch transactions: {}", e.getMessage(), e);
            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .message("Error: " + e.getMessage())
                    .statusCode(400)
                    .reconStatus(false)
                    .build();
            return ResponseEntity.badRequest().body(errorResponse);
        }
    }

    @PostMapping("/manual-match/review")
    public ResponseEntity<?> reviewManualMatch(@RequestBody ManualMatchReviewDTO request) {
        try {
            manualExecutionService.reviewManualMatches(request);

            return ResponseEntity.ok(
                    EntityResponse.builder()
                            .message("Manual match " + request.getDecision() + " successfully")
                            .statusCode(200)
                            .reconStatus(true)
                            .build()
            );

        } catch (Exception e) {
            log.error("Error reviewing manual match: {}", e.getMessage(), e);

            return ResponseEntity.badRequest().body(
                    EntityResponse.builder()
                            .message("Error: " + e.getMessage())
                            .statusCode(400)
                            .reconStatus(false)
                            .build()
            );
        }
    }

    @GetMapping("/transactions/pairs")
    public ResponseEntity<EntityResponse<?>> getTransactionPairs(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false)
            Long moduleTypeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        try {
            Pageable pageable = PageRequest.of(page, size);

            Page<TransactionMatchPairDTO> pairs = manualExecutionService.getTransactionPairs(date, moduleTypeId,  pageable);

            Map<String, Object> payload = new HashMap<>();
            payload.put("content", pairs.getContent());
            payload.put("currentPage", pairs.getNumber());
            payload.put("totalItems", pairs.getTotalElements());
            payload.put("totalPages", pairs.getTotalPages());

            EntityResponse<Object> response = new EntityResponse<>();
            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(payload);
            response.setMessage(
                    pairs.isEmpty()
                            ? "No matched transaction pairs found"
                            : "Matched transaction pairs fetched successfully"
            );

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("Error fetching transaction pairs: {}", e.getMessage(), e);
            throw new RuntimeException("Error fetching transaction pairs.");
        }
    }

    @GetMapping("/by-status")
    public ResponseEntity<EntityResponse<?>> getPendingManualMatches(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam(required = false) Long moduleTypeId,
            @RequestParam(required = false) ManualMatchStatus manualMatchStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            EntityResponse<?> response = manualExecutionService.getPendingRecords(date, moduleTypeId, manualMatchStatus,  pageable);

            return ResponseEntity.status(HttpStatus.valueOf(response.getStatusCode())).body(response);

        } catch (Exception e) {
            log.error("Error fetching pending manual matches: {}", e.getMessage(), e);
            throw new RuntimeException("Error fetching pending manual matches.");
        }

    }





}
