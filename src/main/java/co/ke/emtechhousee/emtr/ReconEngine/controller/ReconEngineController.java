package co.ke.emtechhousee.emtr.ReconEngine.controller;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ManualExecutionRequestDetailDto;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ManualExecutionRequestDto;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconRequestDto;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReviewManualExecutionRequestDto;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconSuccess;
import co.ke.emtechhousee.emtr.ReconEngine.models.ManualExecutionRequest;
import co.ke.emtechhousee.emtr.ReconEngine.services.ManualExecution;
import co.ke.emtechhousee.emtr.ReconEngine.services.ReconLockRegistry;
import co.ke.emtechhousee.emtr.ReconEngine.services.ReconciliationEngine;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Date;
import java.util.Map;


@Slf4j
@RequiredArgsConstructor
@RequestMapping("api/v1/recon")
@RestController
@CrossOrigin
public class ReconEngineController {

    private final ReconciliationEngine reconciliationEngine;
    private final ManualExecution manualMatcher;
    private final ReconHelperMethods helperMethods;
    private final AuditTrailProvider audit;
    private final ReconLockRegistry lockRegistry;

    @PostMapping("/requestManualMatch")
    public ResponseEntity<ManualExecutionRequestDetailDto> createManualMatchRequest(
            @RequestBody ManualExecutionRequestDto requestDto) {
        ManualExecutionRequestDetailDto response = manualMatcher.createManualMatchRequest(requestDto);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/getAllManualTriggerRequests")
    public ResponseEntity<ApiResponse<PagedResponse<ManualExecutionRequestDetailDto>>> getRequests(
            @RequestParam(required = false) Long glId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction) {

        ManualExecutionRequest.ManualMatchStatus statusEnum = helperMethods.validateAndConvertStatus(status);
        ManualExecutionRequest.ActionType actionEnum = helperMethods.validateAndConvertAction(action);

        Sort sort = direction.equalsIgnoreCase("desc") ?
                Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);

        Page<ManualExecutionRequestDetailDto> data = manualMatcher.getRequests(
                glId, reconDate, statusEnum, actionEnum, pageable);

        String feedback = data.getContent().isEmpty() ?
                "No manual match requests found." :
                "Manual match requests fetched successfully.";

        ApiResponse<PagedResponse<ManualExecutionRequestDetailDto>> response = ResponseBuilder.paged(data.getContent(), data.getNumber(), data.getTotalElements(), data.getTotalPages(), feedback);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/manualExecutionRequestsAnalytics")
    public ResponseEntity<ApiResponse<Map<String, Long>>> getAnalyticsCounts(
            @RequestParam(required = false) Long glId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam(required = false) String action) {

        ManualExecutionRequest.ActionType actionEnum = helperMethods.validateAndConvertAction(action);
        Map<String, Long> counts = manualMatcher.getAnalyticsCounts(glId, reconDate, actionEnum);

        String feedback = "Analytics counts fetched successfully.";
        ApiResponse<Map<String, Long>> response = ResponseBuilder.success(counts, feedback);

        return ResponseEntity.ok(response);
    }

    @PutMapping("/reviewManualExecutionRequest")
    public ResponseEntity<ApiResponse<ManualExecutionRequestDetailDto>> reviewManualMatchRequest(@RequestBody ReviewManualExecutionRequestDto reviewManualMatchRequestDto) {
        ManualExecutionRequestDetailDto manualMatchRequestDetailDto = manualMatcher.reviewManualMatchRequest(reviewManualMatchRequestDto);
        String action = reviewManualMatchRequestDto.isApprove() ? "approved" : "rejected";
        String message = String.format("Manual match request %s successfully %s.", reviewManualMatchRequestDto.getRequestId(), action);

        ApiResponse<ManualExecutionRequestDetailDto> response = ResponseBuilder.success(manualMatchRequestDetailDto, message);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/executeManualExecution")
    public ResponseEntity<ApiResponse<Map<String, String>>> executeManualMatch(@RequestBody Long requestId) {
        manualMatcher.executeManualMatch(requestId);

        String message = String.format("Manual match request #%s executed successfully.", requestId);
        Map<String, String> result = Map.of(
                "message", message,
                "requestId", requestId.toString(),
                "status", "EXECUTED"
        );
        ApiResponse<Map<String, String>> response = ResponseBuilder.success(result, message);
        return ResponseEntity.ok(response);
    }


    @PostMapping("/init")
    public ResponseEntity<?> initiateReconciliation(@RequestBody ReconRequestDto reconRequest) {
        try {
            return  reconciliationEngine.executeReconciliation(reconRequest.getModuleTypeId(), reconRequest.getProcessingDate());
        } catch (Exception e) {
            log.error("Error during reconciliation init: {}", e.getMessage(), e);
            lockRegistry.release(reconRequest.getModuleTypeId());

            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .message("Error: " + e.getMessage())
                    .statusCode(400)
                    .reconStatus(false)
                    .build();

            return ResponseEntity.badRequest().body(errorResponse);
        }
    }


}
