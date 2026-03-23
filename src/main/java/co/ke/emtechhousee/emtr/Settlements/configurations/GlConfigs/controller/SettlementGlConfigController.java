package co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.controller;

import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.dto.SettlementGlConfigDTO;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.models.SettlementGlConfig;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.services.SettlementGlConfigService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/settlement-gl-config")
@RequiredArgsConstructor
@Slf4j
public class SettlementGlConfigController {

    private final SettlementGlConfigService service;

    // Allowed sortable fields for safety
    private static final List<String> ALLOWED_SORT_FIELDS = List.of(
            "id", "glAccount", "configType", "createdBy", "updatedBy"
    );

    //Helper: create pageable
    private Pageable createPageable(Integer page, Integer size, String sortBy, String direction) {
        int validatedPage = Math.max(0, page);
        int validatedSize = (size == null || size < 1 || size > 100) ? 10 : size;
        String validatedSortBy = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "id";
        Sort sort = "desc".equalsIgnoreCase(direction) ? Sort.by(validatedSortBy).descending()
                : Sort.by(validatedSortBy).ascending();
        return PageRequest.of(validatedPage, validatedSize, sort);
    }

    //  CRUD Endpoints
    @PostMapping
    public ResponseEntity<SettlementGlConfigDTO> create(@Valid @RequestBody SettlementGlConfigDTO dto) {
        return ResponseEntity.status(201).body(service.createSettlementGlConfig(dto));
    }

    @PutMapping("/{id}")
    public ResponseEntity<SettlementGlConfigDTO> update(@PathVariable Long id, @Valid @RequestBody SettlementGlConfigDTO dto) {
        return ResponseEntity.ok(service.updateSettlementGlConfig(id, dto));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SettlementGlConfigDTO> getById(@PathVariable Long id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/approve/{id}")
    public ResponseEntity<SettlementGlConfigDTO> approve(@PathVariable Long id) {
        return ResponseEntity.ok(service.approve(id));
    }

    @PostMapping("/reject/{id}")
    public ResponseEntity<SettlementGlConfigDTO> reject(@PathVariable Long id, @RequestParam String reason) {
        return ResponseEntity.ok(service.reject(id, reason.trim()));
    }

    // Paging + Search
    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<SettlementGlConfigDTO>>> getAll(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") Integer page,
            @RequestParam(defaultValue = "10") Integer size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction
    ) {
        Pageable pageable = createPageable(page, size, sortBy, direction);
        Page<SettlementGlConfigDTO> resultPage;

        if (keyword == null || keyword.isBlank()) {
            resultPage = service.getAllPaginated(pageable);
        } else {
            resultPage = service.search(keyword.trim(), pageable);
        }

        return ResponseEntity.ok(ResponseBuilder.paged(resultPage));
    }

    //  Filter by Approval Status
    @GetMapping("/by-approval-status")
    public ResponseEntity<ApiResponse<PagedResponse<SettlementGlConfigDTO>>> getByApprovalStatus(
            @RequestParam String status, // PENDING, APPROVED, REJECTED
            @RequestParam(defaultValue = "0") Integer page,
            @RequestParam(defaultValue = "10") Integer size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction
    ) {
        Pageable pageable = createPageable(page, size, sortBy, direction);
       ApprovalStatus approvalStatus;

        try {
            approvalStatus = ApprovalStatus.valueOf(status.toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid approval status: " + status + ". Valid values: PENDING, APPROVED, REJECTED");
        }

        Page<SettlementGlConfigDTO> resultPage = service.getByApprovalStatus(approvalStatus, pageable);
        return ResponseEntity.ok(ResponseBuilder.paged(resultPage));
    }

    //  Filter by Status (active/inactive)
    @GetMapping("/by-status")
    public ResponseEntity<ApiResponse<List<SettlementGlConfigDTO>>> getByStatus(
            @RequestParam Boolean status
    ) {
        List<SettlementGlConfigDTO> result = service.getByStatus(status);
        return ResponseEntity.ok(ResponseBuilder.success(result, "Fetched by status"));
    }
}