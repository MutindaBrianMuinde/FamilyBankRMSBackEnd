package co.ke.emtechhousee.emtr.Utils.GLBalances.Controller;

import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceBulkActionResult;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceBulkApproveRequest;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceBulkRejectRequest;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceRequestDTO;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceResponseDTO;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceUploadSummary;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Service.GlBalanceService;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Service.ManualBalanceTemplateService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/gl-balances")
@CrossOrigin
public class GlBalanceController {

    private final GlBalanceService glBalanceService;
    private final ManualBalanceTemplateService manualBalanceTemplateService;

    @PostMapping(value = "/manual/bulk-upload", consumes = "multipart/form-data")
    public ResponseEntity<ApiResponse<ManualBalanceUploadSummary>> bulkUploadManualBalances(
            @RequestParam("file") MultipartFile file,
            @RequestParam("moduleTypeId") Long moduleTypeId,
            @RequestParam("glMaintenanceId") Long glMaintenanceId,
            @RequestParam("saveToDb") Boolean saveToDb
    ) {
        ManualBalanceUploadSummary summary = glBalanceService.bulkUploadManualBalances(
                file, moduleTypeId, glMaintenanceId, Boolean.TRUE.equals(saveToDb));
        return ResponseEntity.ok(ResponseBuilder.success(summary, summary.getMessage()));
    }

    @GetMapping("/manual/bulk-upload/template")
    public ResponseEntity<byte[]> downloadManualBalanceBulkUploadTemplate() throws IOException {
        byte[] template = manualBalanceTemplateService.generateTemplate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"manual_balance_bulk_upload_template.xlsx\"")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(template.length)
                .body(template);
    }

    @PostMapping("/manual")
    public ResponseEntity<EntityResponse<ManualBalanceResponseDTO>> manuallyInsertBalance(
            @Valid @RequestBody ManualBalanceRequestDTO request
    ) throws Exception {
        return ResponseEntity.ok(glBalanceService.manuallyInsertBalance(request));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<ManualBalanceResponseDTO>>> getAllManualBalances(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String direction
    ) {
        Sort sort = direction.equalsIgnoreCase("asc")
                ? Sort.by(sortBy).ascending()
                : Sort.by(sortBy).descending();

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<ManualBalanceResponseDTO> balancePage = glBalanceService.getManualBalances(pageable);

        return ResponseEntity.ok(ResponseBuilder.paged(balancePage));
    }

    @GetMapping("/approval-status/{approvalStatus}")
    public ResponseEntity<ApiResponse<PagedResponse<ManualBalanceResponseDTO>>> getManualBalancesByApprovalStatus(
            @PathVariable String approvalStatus,
            @RequestParam(required = false) Long moduleTypeId,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String direction
    ) {
        GLBalance.ApprovalStatus status;
        try {
            status = GLBalance.ApprovalStatus.valueOf(approvalStatus.toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid approval status. Allowed values: PENDING, APPROVED, REJECTED");
        }

        Sort sort = direction.equalsIgnoreCase("asc")
                ? Sort.by(sortBy).ascending()
                : Sort.by(sortBy).descending();

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<ManualBalanceResponseDTO> balancePage = glBalanceService.getManualBalancesByApprovalStatus(status, moduleTypeId, search, pageable);

        return ResponseEntity.ok(ResponseBuilder.paged(balancePage));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ManualBalanceResponseDTO>> getManualBalanceById(@PathVariable Long id) {
        ManualBalanceResponseDTO response = glBalanceService.getManualBalanceById(id);
        return ResponseEntity.ok(ResponseBuilder.success(response, "Balance fetched successfully"));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ManualBalanceResponseDTO>> updateManualBalance(
            @PathVariable Long id,
            @Valid @RequestBody ManualBalanceRequestDTO request
    ) throws Exception {
        ManualBalanceResponseDTO response = glBalanceService.updateManualBalance(id, request);
        return ResponseEntity.ok(ResponseBuilder.success(response, "Balance updated successfully"));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteManualBalance(@PathVariable Long id) {
        glBalanceService.deleteManualBalance(id);
        return ResponseEntity.ok(ResponseBuilder.success(null, "Balance deleted successfully"));
    }

    @PostMapping("/approve/{id}")
    public ResponseEntity<ApiResponse<ManualBalanceResponseDTO>> approveManualBalance(@PathVariable Long id) {
        ManualBalanceResponseDTO response = glBalanceService.approveManualBalance(id);
        return ResponseEntity.ok(ResponseBuilder.success(response, "Balance approved successfully"));
    }

    @PostMapping("/reject/{id}")
    public ResponseEntity<ApiResponse<ManualBalanceResponseDTO>> rejectManualBalance(
            @PathVariable Long id,
            @RequestParam String reason
    ) {
        ManualBalanceResponseDTO response = glBalanceService.rejectManualBalance(id, reason);
        return ResponseEntity.ok(ResponseBuilder.success(response, "Balance rejected successfully"));
    }

    @PostMapping("/manual/bulk-approve")
    public ResponseEntity<ApiResponse<ManualBalanceBulkActionResult>> bulkApproveManualBalances(
            @Valid @RequestBody ManualBalanceBulkApproveRequest request
    ) {
        ManualBalanceBulkActionResult result = glBalanceService.bulkApproveManualBalances(request.getIds());
        return ResponseEntity.ok(ResponseBuilder.success(result, result.getMessage()));
    }

    @PostMapping("/manual/bulk-reject")
    public ResponseEntity<ApiResponse<ManualBalanceBulkActionResult>> bulkRejectManualBalances(
            @Valid @RequestBody ManualBalanceBulkRejectRequest request
    ) {
        ManualBalanceBulkActionResult result = glBalanceService.bulkRejectManualBalances(request.getIds(), request.getReason());
        return ResponseEntity.ok(ResponseBuilder.success(result, result.getMessage()));
    }
}
