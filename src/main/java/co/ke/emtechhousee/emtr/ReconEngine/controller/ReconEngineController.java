package co.ke.emtechhousee.emtr.ReconEngine.controller;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.*;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ManualExecution.Services.ManualExecutionService;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.PreprocessingConfigurationsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.PreprocessingConfigs;
import co.ke.emtechhousee.emtr.ReconEngine.services.ReconciliationEngine;
import co.ke.emtechhousee.emtr.ReconEngine.services.OnboardExceptionsService;
import co.ke.emtechhousee.emtr.ReconEngine.services.ExceptionTemplateService;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.exceptions.dto.FileMissChoiceException;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.LinkedHashMap;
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
    private final ExceptionTemplateService exceptionTemplateService;
    private final PreprocessingConfigs preprocessingConfigs;
    private final PreprocessingConfigurationsRepository preprocessingConfigurationsRepository;


//    @HasContextualPolicy(permission = "Initialize Reconciliation", category = PERMISSION_CATEGORY.MODULE,moduleField = "moduleTypeId")
    @PostMapping("/init")
    public ResponseEntity<?> initiateReconciliation(@RequestBody ReconRequestDto reconRequest) {
        try {
            return  reconciliationEngine.executeReconciliation(reconRequest.getModuleTypeId(), reconRequest.getReconDate(), reconRequest.getSessionId(), Boolean.TRUE.equals(reconRequest.getProceedOnFileMiss()));
        } catch (FileMissChoiceException fmce) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("status",        "FILE_MISSING_ACTION_REQUIRED");
            body.put("missingCount",  fmce.getMissingFiles().size());
            body.put("missingFiles",  fmce.getMissingFiles().stream()
                    .map(m -> Map.of(
                            "missingFile", m.fileName()
                    ))
                    .toList());
            body.put("message", fmce.getMessage());
            body.put("actions", Map.of(
                    "investigate", "Cancel and investigate the missing files listed above.",
                    "proceed",     "Re-submit with proceedOnFileMiss=true to continue without the missing files."
            ));
            return ResponseEntity.accepted().body(body);
        }
        catch (Exception e) {
            log.error("Error during reconciliation init: {}", e.getMessage(), e);

            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .message("Error: " + e.getMessage())
                    .statusCode(400)
                    .reconStatus(false)
                    .build();

            return ResponseEntity.badRequest().body(errorResponse);
        }
    }

    @PostMapping("/create-pre-engine-configs")
    public ResponseEntity<?> createPreprocessingconfigs(@RequestBody PreprocessingConfigurationDTO preprocessingConfigurationDTO) {
        return ResponseEntity.status(201).body(preprocessingConfigs.create(preprocessingConfigurationDTO));
    }

    @PutMapping("/updatepreengineconfigs/{id}")
    public ResponseEntity<?> update(@PathVariable Long id, @RequestBody PreprocessingConfigurationDTO dto) {
        return ResponseEntity.ok(preprocessingConfigs.update(id, dto));
    }

    @GetMapping("getpreengineconfigs/{id}")
    public ResponseEntity<?> getById(@PathVariable Long id) {
        return ResponseEntity.ok(preprocessingConfigs.getById(id));
    }

    @GetMapping("/getConfigbyModuletype/{moduleTypeId}")
    public ResponseEntity<?> getByModuleType(@PathVariable Long moduleTypeId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<PreprocessingConfigsResponseDTO> data = preprocessingConfigs.getByModuleType(moduleTypeId, pageable);
        String feedback = data.getContent().isEmpty() ? "No configs found." : "Configs fetched successfully.";
        ApiResponse<?> response = ResponseBuilder.paged(data.getContent(), data.getNumber(), data.getTotalElements(), data.getTotalPages(), feedback);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/toggle-config-active/{id}")
    public ResponseEntity<?> toggleActive(@PathVariable Long id) {
        return ResponseEntity.ok(preprocessingConfigs.toggleActive(id));
    }

    @GetMapping("/getAllPreengineConfigs")
    public ResponseEntity<?> findAll(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction
    ) {
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<PreprocessingConfigsResponseDTO> data = preprocessingConfigs.getAllPreprocessingConfigs(pageable);
        String feedback = data.getContent().isEmpty() ? "No configs found." : "Configs fetched successfully.";
        ApiResponse<?> response = ResponseBuilder.paged(data.getContent(), data.getNumber(), data.getTotalElements(), data.getTotalPages(), feedback);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/amount-columns")
    public ResponseEntity<?> getAmountColumns() {
        return ResponseEntity.ok(preprocessingConfigs.getConfigurableAmountColumns());
    }



    @GetMapping("/check-exists")
    public ResponseEntity<?> checkReconExistsByModuleTypeAndReconDate(
            @RequestParam("reconDate") @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam(value = "sessionId", required = false) Long sessionId,
            @RequestParam("moduleTypeId") Long moduleTypeId
    ) {
        boolean exists = helperMethods.checkReconAlreadyExists(reconDate, moduleTypeId, sessionId);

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
    public ResponseEntity<TransactionUploadSummary> uploadTransactions(@RequestParam("file") MultipartFile file, @RequestParam("moduleTypeId") Long moduleTypeId, @RequestParam("glMaintenanceId") Long glMaintenanceId, @RequestParam("saveToDb") Boolean saveToDb)
                                                                {
        TransactionUploadSummary summary = onboardingExceptionService.importTransactions(file, moduleTypeId, glMaintenanceId, saveToDb);

        return ResponseEntity.ok(summary);
    }
    @PostMapping(value = "/onboard-exception-template", consumes = "multipart/form-data")
    public ResponseEntity<TransactionUploadSummary> OnboardExceptions(@RequestParam("file") MultipartFile file, @RequestParam("moduleTypeId") Long moduleTypeId, @RequestParam("glMaintenanceId") Long glMaintenanceId, @RequestParam("saveToDb") Boolean saveToDb,
                                                                       @Parameter(
                                                                               description = "Date format of the file's date column. Common values: dd/MM/yyyy, MM/dd/yyyy, dd-MM-yyyy, yyyy-MM-dd",
                                                                               example = "dd/MM/yyyy",
                                                                               required = true
                                                                       )
                                                                       @RequestParam(value = "dateFormat",required = false)String dateFormat) {
        TransactionUploadSummary summary = onboardingExceptionService.onboardExceptionsFromTemplate(file, moduleTypeId, glMaintenanceId, saveToDb,dateFormat);

        return ResponseEntity.ok(summary);
    }


    @GetMapping("/onboard-exceptions/template")
    public ResponseEntity<Resource> downloadTemplateSessionstat() throws IOException {
        byte[] bytes = onboardingExceptionService.buildTemplate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=exception_onboarding_template.xlsx")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(bytes.length)
                .body(new ByteArrayResource(bytes));
    }


    @GetMapping("/onboarding-template")
    public ResponseEntity<byte[]> downloadTemplate() throws Exception {
        byte[] template = exceptionTemplateService.generateTemplate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"exceptions_template.xlsx\"")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(template.length)
                .body(template);
    }

}
