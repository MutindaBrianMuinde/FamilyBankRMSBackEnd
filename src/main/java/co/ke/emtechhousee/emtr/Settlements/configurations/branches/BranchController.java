package co.ke.emtechhousee.emtr.Settlements.configurations.branches;

import co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto.BranchRequest;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto.BranchResponse;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto.BranchUploadResult;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("api/v1/branches")
public class BranchController {

    private final BranchService branchService;
    private final BranchBatchUploadService branchBatchUploadService;

    public BranchController(BranchService branchService,
                            BranchBatchUploadService branchBatchUploadService) {
        this.branchService = branchService;
        this.branchBatchUploadService = branchBatchUploadService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<BranchResponse>> createBranch(@Valid @RequestBody BranchRequest request) {
        return ResponseEntity.status(201).body(branchService.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<BranchResponse>> updateBranch(@PathVariable Long id, @Valid @RequestBody BranchRequest request) {
        return ResponseEntity.ok(branchService.update(id, request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<BranchResponse>> getById(@PathVariable Long id) {
        return ResponseEntity.ok(branchService.findById(id));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<BranchResponse>>> fetchBranches(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String searchValue,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long moduleTypeId,
            @RequestParam(required = false) Long subsidiaryId
    ) {
        return ResponseEntity.ok(branchService.fetchBranches(page, size, sortBy, direction, status, searchValue, moduleTypeId, subsidiaryId));
    }

    @PutMapping("/{id}/verify")
    public ResponseEntity<ApiResponse<BranchResponse>> verify(@PathVariable Long id) {
        return ResponseEntity.ok(branchService.verify(id));
    }

    /**
     * GET /api/v1/branches/template
     * Downloads the Excel template users should fill in for batch upload.
     */
    @GetMapping("/template")
    public ResponseEntity<byte[]> downloadTemplate() throws IOException {
        byte[] template = branchBatchUploadService.generateTemplate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"branch_upload_template.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(template.length)
                .body(template);
    }

    /**
     * POST /api/v1/branches/batch-upload
     * Accepts a filled-in Excel file (using the template format) and creates
     * branches row by row. Returns a per-row success/failure summary.
     */
    @PostMapping(value = "/batch-upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<BranchUploadResult>> batchUpload(
            @RequestPart("file") MultipartFile file) throws IOException {

        if (file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file is empty.");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || (!filename.endsWith(".xlsx") && !filename.endsWith(".xls"))) {
            throw new IllegalArgumentException("Only Excel files (.xlsx / .xls) are accepted.");
        }

        BranchUploadResult result = branchBatchUploadService.processBatchUpload(file);
        String message = String.format("Batch upload complete. %d succeeded, %d failed out of %d rows.",
                result.getSuccessCount(), result.getFailureCount(), result.getTotalRows());
        return ResponseEntity.ok(ResponseBuilder.success(result, message));
    }
}

