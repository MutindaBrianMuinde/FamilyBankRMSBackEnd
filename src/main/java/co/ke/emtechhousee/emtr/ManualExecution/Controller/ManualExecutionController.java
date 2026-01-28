package co.ke.emtechhousee.emtr.ManualExecution.Controller;

import co.ke.emtechhousee.emtr.ManualExecution.DTO.ManualMatchRequestDTO;
import co.ke.emtechhousee.emtr.ManualExecution.DTO.PendingManualMatchDTO;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchReviewDTO;
import co.ke.emtechhousee.emtr.ManualExecution.Services.ManualExecutionService;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RequiredArgsConstructor
@RequestMapping("api/v1/manual-execution")
@RestController
@CrossOrigin
public class ManualExecutionController {
    private final ManualExecutionService manualExecutionService;
    @PostMapping("/manual-match")
    public ResponseEntity<?> createManualMatch(
            @RequestBody @Valid ManualMatchRequestDTO request
    ) {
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

    @PostMapping("/manual-match/review")
    public ResponseEntity<?> reviewManualMatch(
            @RequestBody ManualMatchReviewDTO request
    ) {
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

    @GetMapping("/manual-match/pending")
    public ResponseEntity<?> getPendingManualMatches(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        try {
            Page<PendingManualMatchDTO> result = manualExecutionService.getPendingManualMatches(page, size);
            return ResponseEntity.ok(
                    EntityResponse.builder()
                            .message("Pending manual match requests")
                            .entity(result)
                            .statusCode(200)
                            .reconStatus(true)
                            .build()
            );

        } catch (Exception e) {
            log.error("Error fetching pending manual matches", e);

            return ResponseEntity.badRequest().body(
                    EntityResponse.builder()
                            .message("Error: " + e.getMessage())
                            .statusCode(400)
                            .reconStatus(false)
                            .build()
            );
        }
    }



}
