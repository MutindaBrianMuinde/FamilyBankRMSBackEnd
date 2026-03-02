package co.ke.emtechhousee.emtr.ReconEngine.controller;

import co.ke.emtechhousee.emtr.Auth.Config.Http.AuthenticationManager;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PermissionCategory;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.*;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.ManualExecution.DTO.ManualMatchRequestDTO;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.*;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.models.ManualExecutionRequest;
import co.ke.emtechhousee.emtr.ManualExecution.Services.ManualExecutionService;
import co.ke.emtechhousee.emtr.ReconEngine.services.ReconciliationEngine;
import co.ke.emtechhousee.emtr.ReconEngine.services.OnboardExceptionsService;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;




@Slf4j
@RequiredArgsConstructor
@RequestMapping("api/v1/recon")
@RestController
@CrossOrigin
public class ReconEngineController {

    private final ReconciliationEngine reconciliationEngine;
    private final ManualExecutionService manualExecutionService;
    private final ReconHelperMethods helperMethods;
    private final AuditTrailProvider audit;
    private final OnboardExceptionsService onboardingExceptionService;


    @AuthenticationManager.HasPolicy(permission = "Initialize Reconciliation", category = PermissionCategory.MODULE,moduleField = "moduleTypeId")
    @PostMapping("/init")
    public ResponseEntity<?> initiateReconciliation(@RequestBody ReconRequestDto reconRequest) {
        try {
            return  reconciliationEngine.executeReconciliation(reconRequest.getModuleTypeId(), reconRequest.getReconDate());
        } catch (Exception e) {
            log.error("Error during reconciliation init: {}", e.getMessage(), e);

            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .message("Error: " + e.getMessage())
                    .statusCode(400)
                    .reconStatus(false)
                    .build();

            return ResponseEntity.badRequest().body(errorResponse);
        }
    }


    @GetMapping("/check-exists")
    public ResponseEntity<?> checkReconExistsByModuleTypeAndReconDate(
            @RequestParam("reconDate") @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam("moduleTypeId") Long moduleTypeId
    ) {
        boolean exists = helperMethods.checkReconAlreadyExists(reconDate, moduleTypeId);

        return ResponseEntity.ok(
                EntityResponse.builder()
                        .message(String.valueOf(exists))
                        .statusCode(HttpStatus.OK.value())
                        .reconDate(reconDate)
                        .build()
        );
    }



    @PostMapping("/create-preference-table")
    public ResponseEntity<ApiResponse> createTransactionTable(@RequestBody TransactionPreferenceRequestDTO transactionPreferenceRequestDTO) {
        reconciliationEngine.createTransactionPreferenceTable(transactionPreferenceRequestDTO);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse(true, "Transaction preference table created", HttpStatus.CREATED.value(), null, null));
    }

    @GetMapping("/search-preference-table")
    public ResponseEntity<ApiResponse> getTransactionPreferenceTable(@RequestParam(required = false) String email,
                                                                     @RequestParam(required = false) Long moduleTypeId,
                                                                     @RequestParam(required = false) String statusClassificationId,
                                                                     @RequestParam(required = false)Long id,
                                                                     @RequestParam(defaultValue = "0")int pageNumber,
                                                                     @RequestParam(defaultValue = "50")int pageSize) {

      Page<TransactionPreferenceRequestDTO> tpResponse= reconciliationEngine.getPreferenceRecords(email,moduleTypeId,statusClassificationId,id,PageRequest.of(pageNumber,pageSize));
       return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>(true,tpResponse,HttpStatus.OK.value(), "Preference table retrieved succesfully", LocalDateTime.now().toString()));
    }

    @GetMapping("/get-preference-table-by-module-type-and-status")
    public ResponseEntity<ApiResponse> getTransactionPreferenceTableByModuleTypeAndStatus(@RequestParam Long moduleTypeId,@RequestParam String statusClassificationName){
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse(true,reconciliationEngine
                .getPreferenceByModuleIdAndStatusClassificationName(moduleTypeId,statusClassificationName)
                ,HttpStatus.OK.value(), "Preference table retrieved succesfully", LocalDateTime.now().toString()));
    }

    @PostMapping(value = "/onboard-exceptions", consumes = "multipart/form-data")
    public ResponseEntity<TransactionUploadSummary> uploadTransactions(@RequestParam("file") MultipartFile file, @RequestParam("moduleTypeId") Long moduleTypeId, @RequestParam("glMaintenanceId") Long glMaintenanceId, @RequestParam("saveToDb") Boolean saveToDb) {
        TransactionUploadSummary summary = onboardingExceptionService.importTransactions(file, moduleTypeId, glMaintenanceId, saveToDb);

        return ResponseEntity.ok(summary);
    }

}
