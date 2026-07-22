package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.controller;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.*;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services.*;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance.ApprovalStatus;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import lombok.extern.slf4j.Slf4j;
import java.util.*;



@RestController
@RequestMapping("/api/v1/gl-maintenance")
@RequiredArgsConstructor
@Slf4j
public class GlMaintenanceController {

    private final GlMaintenanceService service;
    private final ExcelService excelService;
   
    @PostMapping
    public ResponseEntity<GlMaintenanceDTO> createGlMaintenance(@Valid @RequestBody GlMaintenanceDTO dto) {
        GlMaintenanceDTO created = service.createGlMaintenance(dto);
        return new ResponseEntity<>(created, HttpStatus.CREATED);

    }

    @PutMapping("/{id}")
    public ResponseEntity<GlMaintenanceDTO> updateGlMaintenance(
            @PathVariable Long id,
            @Valid @RequestBody GlMaintenanceDTO dto) {
        GlMaintenanceDTO updated = service.updateGlMaintenance(id, dto);
        return ResponseEntity.ok(updated);
    }

    @GetMapping("/{id}")
    public ResponseEntity<GlMaintenanceDTO> getGlMaintenanceById(@PathVariable Long id) {
        GlMaintenanceDTO dto = service.getGlMaintenanceById(id);
        return ResponseEntity.ok(dto);
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<GlMaintenanceDTO>>> getGls() {

        List<GlMaintenanceDTO> list = service.getGls();

        String message = list.isEmpty()
                ? "No GL maintenance accounts found."
                : "GL maintenance records fetched successfully.";

        ApiResponse<PagedResponse<GlMaintenanceDTO>> response =
                ResponseBuilder.paged(
                        list,
                        0,                  // page number
                        list.size(),         // total elements
                        1,                  // total pages
                        message
                );

        return ResponseEntity.ok(response);
    }



    @GetMapping("/paginated")
    public ResponseEntity<ApiResponse<PagedResponse<GlMaintenanceDTO>>> getAllGlMaintenance(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, @RequestParam(defaultValue = "id") String sortBy, 
        @RequestParam(defaultValue = "asc") String direction) {
        
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<GlMaintenanceDTO> pagedResult = service.getAllGlMaintenance(pageable);
        
        String message = pagedResult.getContent().isEmpty() ? "No GL maintenance accounts found." : "GL maintenance records fetched successfully.";
        
        ApiResponse<PagedResponse<GlMaintenanceDTO>> response = ResponseBuilder.paged(pagedResult.getContent(), pagedResult.getNumber(), pagedResult.getTotalElements(), pagedResult.getTotalPages(), message);
        
        return ResponseEntity.ok(response);
    }

    @GetMapping("/search")
    public ResponseEntity<ApiResponse<PagedResponse<GlMaintenanceDTO>>> searchGlMaintenance(
            @RequestParam String searchValue,
            @RequestParam(required = false, defaultValue = "true") Boolean activeOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction) {

        Sort sort = direction.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);

        Page<GlMaintenanceDTO> pagedResult =
                service.search(searchValue, activeOnly, pageable);

        String message = pagedResult.getContent().isEmpty()
                ? "No GL maintenance accounts found."
                : activeOnly
                ? "Active approved GL maintenance records found"
                : "GL maintenance searched found";

        ApiResponse<PagedResponse<GlMaintenanceDTO>> response =
                ResponseBuilder.paged(
                        pagedResult.getContent(),
                        pagedResult.getNumber(),
                        pagedResult.getTotalElements(),
                        pagedResult.getTotalPages(),
                        message
                );

        return ResponseEntity.ok(response);
    }


    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteGlMaintenance(@PathVariable Long id) {
        service.deleteGlMaintenance(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/approval-status/{approvalStatus}")
    public ResponseEntity<ApiResponse<PagedResponse<GlMaintenanceDTO>>> getAllByApprovalStatus(@PathVariable String approvalStatus, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, @RequestParam(defaultValue = "id") String sortBy, @RequestParam(defaultValue = "asc") String direction) {

        ApprovalStatus status;
        try {
            status = ApprovalStatus.valueOf(approvalStatus.toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Invalid approval status. Allowed values: PENDING, APPROVED, REJECTED"
            );
        }

        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending()  : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);

        Page<GlMaintenanceDTO> pagedResult = service.getAllByApprovalStatus(status, pageable);

        String message = pagedResult.isEmpty() ? "No GL maintenance accounts found." : "GL maintenance records fetched successfully.";

        ApiResponse<PagedResponse<GlMaintenanceDTO>> response = ResponseBuilder.paged(pagedResult.getContent(), pagedResult.getNumber(), pagedResult.getTotalElements(), pagedResult.getTotalPages(), message);

        return ResponseEntity.ok(response);
    }


    @GetMapping("/status/{status}")
    public ResponseEntity<List<GlMaintenanceDTO>> getGlMaintenanceByStatus(@PathVariable Boolean status) {
        List<GlMaintenanceDTO> list = service.getGlMaintenanceByStatus(status);
        return ResponseEntity.ok(list);
    }

    @GetMapping("/module-type/{moduleTypeId}")
    public ResponseEntity<List<GlMaintenanceDTO>> getActiveGlMaintenanceByModuleTypeId(@PathVariable Long moduleTypeId) {
        List<GlMaintenanceDTO> list = service.getActiveGlMaintenanceByModuleTypeId(moduleTypeId);
        return ResponseEntity.ok(list);
    }

    @GetMapping("/module-type/{moduleTypeId}/has-variance-charge-flag")
    public ResponseEntity<Boolean> hasActiveGlWithFlagVarianceAsCharge(@PathVariable Long moduleTypeId) {
        return ResponseEntity.ok(service.hasActiveGlWithFlagVarianceAsCharge(moduleTypeId));
    }


    @GetMapping("/download-template")
    public ResponseEntity<Resource> downloadTemplate() 
    {
        Resource resource = excelService.downloadTemplate();
        
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, 
                        "attachment; filename=gl_maintenance_template.xlsx")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(resource);
    }

    @PostMapping(value = "/bulk-import", consumes = "multipart/form-data")
    public ResponseEntity<ExcelImportResponse> bulkImport(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            ExcelImportResponse response = new ExcelImportResponse();
            response.setMessage("Please select a file to upload");
            return ResponseEntity.badRequest().body(response);
        }

        log.info("Received file to import .... {}", file.getOriginalFilename());
        ExcelImportResponse response = excelService.importGlMaintenance(file);
        return ResponseEntity.ok(response);
    }


    @PostMapping("/approve/{id}")
    public ResponseEntity<GlMaintenanceDTO> approve(@PathVariable Long id) {
        return ResponseEntity.ok(service.approve(id));
    }

    @PostMapping("/reject/{id}")
    public ResponseEntity<GlMaintenanceDTO> reject(@PathVariable Long id, @RequestParam String reason) {
        return ResponseEntity.ok(service.reject(id, reason));
    }



}
