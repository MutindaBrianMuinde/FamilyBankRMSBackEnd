package co.ke.emtechhousee.emtr.ReconEngine.controller;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.*;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.PreprocessingConfigs;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.RangeHandler;
import co.ke.emtechhousee.emtr.ReconEngine.models.OnboardingBatch;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.OnboardingBatchRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.outstandingonboarding.ExceptionTemplateService;
import co.ke.emtechhousee.emtr.ReconEngine.services.outstandingonboarding.OnboardExceptionsService;
import co.ke.emtechhousee.emtr.ReconEngine.services.recon.ReconProgressTracker;
import co.ke.emtechhousee.emtr.ReconEngine.services.recon.ReconciliationEngine;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.Httum.TransactionService;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.data.domain.Page;
import co.ke.emtechhousee.emtr.exceptions.dto.FileMissChoiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletResponse;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.springframework.web.multipart.MultipartFile;

@Slf4j
@RequiredArgsConstructor
@RequestMapping("api/v1/recon")
@RestController
@CrossOrigin
public class ReconEngineController {

    private final ReconciliationEngine reconciliationEngine;
    private final ReconHelperMethods helperMethods;
    private final OnboardExceptionsService onboardingExceptionService;
    private final ExceptionTemplateService exceptionTemplateService;
    private final PreprocessingConfigs preprocessingConfigs;
    private final RangeHandler rangeHandler;
    private final ReconProgressTracker reconProgressTracker;
    private final ReconMgtService reconMgtService;
    private final OnboardingBatchRepository onboardingBatchRepository;
    private final TransactionService transactionService;


    @PostMapping("/init")
    public ResponseEntity<?> initiateReconciliation(@RequestBody ReconRequestDto reconRequest) {
        try {
            boolean hasSingleDate = reconRequest.getReconDate() != null && !reconRequest.getReconDate().isBlank();
            boolean hasRangeDate  = reconRequest.getStartDate() != null && !reconRequest.getStartDate().isBlank() && reconRequest.getEndDate()   != null && !reconRequest.getEndDate().isBlank();

            if (hasSingleDate == hasRangeDate) {
                return ResponseEntity.badRequest().body(EntityResponse.builder().message("Provide either reconDate or startDate/endDate range — not both.").statusCode(HttpStatus.BAD_REQUEST.value()).reconStatus(false).build());
            }

            if (hasSingleDate) {
                return rangeHandler.executeDate(reconRequest.getModuleTypeId(), reconRequest.getReconDate(), reconRequest.getSessionId(), Boolean.TRUE.equals(reconRequest.getProceedOnFileMiss()), Boolean.TRUE.equals(reconRequest.getProceedOnDateMismatch()));
            }
            return  rangeHandler.executeRange(reconRequest);
        } catch (FileMissChoiceException fmce) {
            return rangeHandler.buildFileMissResponse(fmce);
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

    @PostMapping("/date-decision")
    public ResponseEntity<?> submitDateDecision(@RequestBody DateDecisionRequest request) {
        try {
            return reconciliationEngine.resumeReconciliation(request.moduleTypeId(), Boolean.TRUE.equals(request.proceed()));
        } catch (Exception e) {
            log.error("Error resuming reconciliation after date decision: {}", e.getMessage(), e);
            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .message("Error: " + e.getMessage())
                    .statusCode(400)
                    .reconStatus(false)
                    .build();
            return ResponseEntity.badRequest().body(errorResponse);
        }
    }

    /**
     * Coarse, stage-based progress for an in-flight (or most recently finished) /init run
     * for this module — poll while /init is running to show a percentage instead of a blank
     * spinner. Not a precise record-count computation; percentages are fixed weights per
     * known stage (file loading, matching, persisting, ...).
     */
    @GetMapping("/init/progress")
    public ResponseEntity<?> getReconciliationProgress(@RequestParam Long moduleTypeId) {
        ReconProgressTracker.ReconProgress progress = reconProgressTracker.getProgress(moduleTypeId);
        if (progress == null) {
            progress = new ReconProgressTracker.ReconProgress(
                    "Not started", 0, "",
                    ReconProgressTracker.Status.COMPLETED, null);
        }
        return ResponseEntity.ok(progress);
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

    /**
     * Latest recon_mgt status (IN_PROGRESS / COMPLETED / FAILED, or null if never run) for a
     * module/date/session — used when switching dates to detect a run already in flight
     * (possibly started from a different tab/session) and resume progress tracking for it.
     */
    @GetMapping("/status")
    public ResponseEntity<?> getReconMgtStatus(
            @RequestParam("reconDate") @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam(value = "sessionId", required = false) Long sessionId,
            @RequestParam("moduleTypeId") Long moduleTypeId
    ) {
        ReconMgtStatus status = reconMgtService.getReconMgtStatus(moduleTypeId, reconDate, sessionId);
        return ResponseEntity.ok(Map.of("status", status != null ? status.name() : ""));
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


    @GetMapping("/list-onboarded")
    public ResponseEntity<ApiResponse<PagedResponse<OnboardingBatchResponse>>> listOnboarded(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "startedAt") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {

        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);

        Page<OnboardingBatchResponse> pagedResult =
                onboardingBatchRepository.findAllOnboarded(pageable);

        String message = pagedResult.getContent().isEmpty() ? "No onboarded batches found." : "Onboarded batches fetched successfully.";

        ApiResponse<PagedResponse<OnboardingBatchResponse>> response =
                ResponseBuilder.paged(
                        pagedResult.getContent(),
                        pagedResult.getNumber(),
                        pagedResult.getTotalElements(),
                        pagedResult.getTotalPages(),
                        message
                );

        return ResponseEntity.ok(response);
    }


    @GetMapping("/search-onboarded")
    public ResponseEntity<ApiResponse<PagedResponse<OnboardingBatchResponse>>> searchOnboarded(
            @RequestParam(required = false) String search,          // ← single search term
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "startedAt") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {

        Sort sort = direction.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);

        Page<OnboardingBatchResponse> pagedResult = onboardingBatchRepository.search(search, pageable);

        String message = pagedResult.getContent().isEmpty()
                ? "No onboarded batches found."
                : "Onboarded batches searched successfully.";

        ApiResponse<PagedResponse<OnboardingBatchResponse>> response =
                ResponseBuilder.paged(
                        pagedResult.getContent(),
                        pagedResult.getNumber(),
                        pagedResult.getTotalElements(),
                        pagedResult.getTotalPages(),
                        message);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/download-onboarded/{id}")
    public void downloadOnboarded(@PathVariable Long id, HttpServletResponse response) throws IOException {
        OnboardingBatch batch = onboardingBatchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Onboarding batch not found: " + id));

        if (batch.getFileContent() == null) {
            throw new ResourceNotFoundException("Original file was not retained for this batch");
        }

        response.setContentType(batch.getContentType() != null
                ? batch.getContentType()
                : "application/octet-stream");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + batch.getFileName() + "\"");
        response.setContentLength(batch.getFileContent().length);
        response.getOutputStream().write(batch.getFileContent());
        response.getOutputStream().flush();
    }


    @Operation(summary = "Endpoint to update transactions table",
            description = "This endpoints acts as an update for transactions table specifically  as per the requirement")
    @PutMapping("/update-transactions")
    public ResponseEntity<ApiResponse> updateTransactions(@RequestBody List<TransactionDetailDto> transactionDetailDtoList){
        transactionService.initiateUpdateTrasactions(transactionDetailDtoList);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true,null,201,"Update successful",LocalDateTime.now().toString()));
    }


}
