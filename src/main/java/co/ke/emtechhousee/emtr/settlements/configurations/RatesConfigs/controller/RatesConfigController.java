package co.ke.emtechhousee.emtr.settlements.configurations.RatesConfigs.controller;

import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.settlements.configurations.RatesConfigs.dto.RatesConfigDTO;
import co.ke.emtechhousee.emtr.settlements.configurations.RatesConfigs.services.RatesConfigService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/rates-config")
@RequiredArgsConstructor
public class RatesConfigController {

    private final RatesConfigService service;

    private static final List<String> ALLOWED_SORT_FIELDS =
            List.of("id", "percentage", "rateType", "createdBy");

    private Pageable createPageable(Integer page, Integer size, String sortBy, String direction) {
        int validatedPage = Math.max(0, page);
        int validatedSize = (size == null || size < 1 || size > 100) ? 10 : size;
        String validatedSortBy = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "id";
        Sort sort = "desc".equalsIgnoreCase(direction)
                ? Sort.by(validatedSortBy).descending()
                : Sort.by(validatedSortBy).ascending();
        return PageRequest.of(validatedPage, validatedSize, sort);
    }

    @PostMapping
    public ResponseEntity<RatesConfigDTO> create(@Valid @RequestBody RatesConfigDTO dto) {
        return ResponseEntity.status(201).body(service.createRatesConfig(dto));
    }

    @PutMapping("/{id}")
    public ResponseEntity<RatesConfigDTO> update(@PathVariable Long id, @Valid @RequestBody RatesConfigDTO dto) {
        return ResponseEntity.ok(service.updateRatesConfig(id, dto));
    }

    @GetMapping("/{id}")
    public ResponseEntity<RatesConfigDTO> getById(@PathVariable Long id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<RatesConfigDTO>>> getAll(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") Integer page,
            @RequestParam(defaultValue = "10") Integer size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction
    ) {
        Pageable pageable = createPageable(page, size, sortBy, direction);
        Page<RatesConfigDTO> resultPage = (keyword == null || keyword.isBlank())
                ? service.getAllPaginated(pageable)
                : service.search(keyword, pageable);
        return ResponseEntity.ok(ResponseBuilder.paged(resultPage));
    }
}