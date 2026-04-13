package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Controllers;

import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.CreateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.UpdateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.VerifyRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.GlobalRollbackRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.RequestStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Services.GlobalRollbackRequestService;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.enums.RollBackType;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/rollbacks")
public class RollbackController {

    private final GlobalRollbackRequestService service;

    public RollbackController(GlobalRollbackRequestService service) {
        this.service = service;
    }

    @Operation(summary = "Endpoint to carry oit settlement rollback")
    @PostMapping("/request-settlement-rollback")
    public ResponseEntity<ApiResponse> createSettlementRollBackRequest(@RequestBody CreateRollbackRequestDto createRollbackRequestDto){
        var rollBack= service.createRequest(createRollbackRequestDto, RollBackType.SETTLEMENT);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse(true,rollBack,201,"Rollback request initiated successfully", LocalDateTime.now().toString()));
    }


    @PostMapping("/request")
    public ResponseEntity<?> createRequest(@RequestBody CreateRollbackRequestDto dto) {
       var rollback= service.createRequest(dto,RollBackType.RECONCILIATION);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ResponseBuilder.success(rollback, "Rollback request initiated successfully."));
    }

    @GetMapping("/get-all-roolbacks")
    public ResponseEntity<?> getAllRequests(
            @RequestParam(required = false) RequestStatus requestStatus,
           @RequestParam(required = false) LocalDate dateFrom,
            @RequestParam(required = false) LocalDate dateTo,
            @RequestParam(required = false) LocalDate reconDate,
            @RequestParam(required = false) String requestedBy,
            @RequestParam(required = false) String verifiedBy,
            @RequestParam(required = false) LocalDate verifiedFrom,
            @RequestParam(required = false) LocalDate verifiedTo,
            @RequestParam(required = false)String searchTerm,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id,desc") String[] sortBy) {

        Sort.Direction direction = sortBy.length > 1 && sortBy[1].equalsIgnoreCase("asc")
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;

        Pageable pageable = PageRequest.of(page, size, Sort.by(direction, sortBy[0]));
      var data = service.getAllRequests(searchTerm,requestStatus,dateFrom,dateTo,reconDate,requestedBy,
              verifiedBy,verifiedFrom,verifiedTo,pageable);

        String message = data.getContent().isEmpty() ? "No rollback records found." : "Rollback history retrieved successfully.";

        return ResponseEntity.ok(ResponseBuilder.paged(
                data.getContent(),
                data.getNumber(),
                data.getTotalElements(),
                data.getTotalPages(),
                message
        ));
    }

    @GetMapping("/get-roll-backs-by-id")
    public ResponseEntity<?> getRequestById(@RequestParam Long id) {
        var request = service.getRequestById(id);

        if (request != null) {
            return ResponseEntity.ok(ResponseBuilder.success(request, "Rollback details retrieved successfully."));
        } else {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ResponseBuilder.failure("Rollback request with ID " + id + " does not exist.", HttpStatus.NOT_FOUND));
        }
    }

    @PostMapping("/verify-rollbacks")
    public ResponseEntity<?> verifyRequest( @RequestBody VerifyRollbackRequestDto verifyRollbackRequestDto) {
        GlobalRollbackRequest verifiedRequest = service.verifyRequest(verifyRollbackRequestDto,RollBackType.RECONCILIATION);

        if (verifiedRequest != null) {
            return ResponseEntity.ok(ResponseBuilder.success(null, "Rollback request verified and status updated."));
        } else {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ResponseBuilder.failure("Unable to verify: Request ID " + verifyRollbackRequestDto.getEntityId() + " not found.", HttpStatus.NOT_FOUND));
        }
    }

    @PostMapping("/verify-rollbacks-settlement")
    public ResponseEntity<?> verifySettlementRollBackRequest( @RequestBody VerifyRollbackRequestDto verifyRollbackRequestDto) {
        GlobalRollbackRequest verifiedRequest = service.verifyRequest(verifyRollbackRequestDto,RollBackType.SETTLEMENT);

        if (verifiedRequest != null) {
            return ResponseEntity.ok(ResponseBuilder.success(null, "Rollback request verified and status updated."));
        } else {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ResponseBuilder.failure("Unable to verify: Request ID " + verifyRollbackRequestDto.getEntityId() + " not found.", HttpStatus.NOT_FOUND));
        }
    }


//    @PostMapping("/process-rollback")
//    public ResponseEntity<?> processRequest(@RequestParam Long id,@RequestParam LocalDate reconDate) {
//        GlobalRollbackRequest processedRequest = service.processRequest(id,reconDate);
//
//        if (processedRequest != null) {
//            return ResponseEntity.ok(ResponseBuilder.success(processedRequest, "Rollback transaction executed successfully."));
//        } else {
//            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
//                    .body(ResponseBuilder.failure("Processing failed: Request not found or not fully approved.", HttpStatus.BAD_REQUEST));
//        }
//    }

    @PutMapping("/update-rollback")
    public ResponseEntity<?> updateRequest(@RequestParam Long id, @RequestBody UpdateRollbackRequestDto dto) {
        GlobalRollbackRequest updatedRequest = service.updateRequest(id, dto);

        if (updatedRequest != null) {
            return ResponseEntity.ok(ResponseBuilder.success(updatedRequest, "Rollback request updated successfully."));
        } else {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ResponseBuilder.failure("Update failed: Rollback request with ID " + id + " not found.", HttpStatus.NOT_FOUND));
        }
    }
}