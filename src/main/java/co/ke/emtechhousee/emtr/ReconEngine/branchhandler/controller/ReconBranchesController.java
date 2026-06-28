package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.controller;


import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos.*;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.services.ReconBranchesService;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.services.bulkupload.ExcelService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/recon-branches")
@RequiredArgsConstructor
public class ReconBranchesController {
    private final ReconBranchesService reconBranchesService;
    private final ExcelService excelService;

    @PostMapping("/create")
    public ResponseEntity<ReconBranchResponse> create(@Valid @RequestBody ReconBranchRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reconBranchesService.createBranch(request));
    }

    @GetMapping("/all")
    public ResponseEntity<Page<ReconBranchListItem>> getAll(@RequestParam(required = false) String search, @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return ResponseEntity.ok(reconBranchesService.getAll(search, pageable));
    }

    @GetMapping("/module-type/{moduleTypeId}")
    public ResponseEntity<List<ReconBranchListItem>> getByModuleTypeId(@PathVariable Long moduleTypeId) {
        return ResponseEntity.ok(reconBranchesService.getByModuleTypeId(moduleTypeId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReconBranchResponse> getById(@PathVariable Long id) {
        return ResponseEntity.ok(reconBranchesService.getById(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ReconBranchResponse> update(@PathVariable Long id, @Valid @RequestBody UpdateRequest request) {
        return ResponseEntity.ok(reconBranchesService.update(id, request));
    }

    @PatchMapping("/{id}/gls")
    public ResponseEntity<ReconBranchResponse> updateGls(
            @PathVariable Long id,
            @RequestBody List<Long> glMaintenanceIds) {
        return ResponseEntity.ok(reconBranchesService.updateGls(id, glMaintenanceIds));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        reconBranchesService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/template")
    public ResponseEntity<Resource> downloadTemplate() {
        ByteArrayResource resource = excelService.buildTemplate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ReconBranchesTemplate.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(resource.contentLength())
                .body(resource);


    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<BranchImportResult> importBranches(@RequestParam("file") MultipartFile file) {
        BranchImportResult result = excelService.importBranches(file);
        HttpStatus status = result.getFailedCount() > 0 && result.getSuccessCount() > 0 ?
                HttpStatus.MULTI_STATUS
                : result.getSuccessCount() == 0
                ? HttpStatus.UNPROCESSABLE_ENTITY
                : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(result);
    }

    @PatchMapping("/bulk-assign-gl")
    public ResponseEntity<BulkBranchResponse> bulkAssignGl(@Valid @RequestBody BulkBranchRequest request) {
        return ResponseEntity.ok(reconBranchesService.assignGlToBranches(request));
    }





}
