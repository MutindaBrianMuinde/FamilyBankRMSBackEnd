package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service.SourceLocationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/source-locations")
@RequiredArgsConstructor
public class SourceLocationController {

    private final SourceLocationService sourceLocationService;

    @PostMapping
    public ResponseEntity<ApiResponse<SourceLocationResponse>> createSourceLocation(
            @Valid @RequestBody SourceLocationRequest request) {

        SourceLocationResponse sourceLocation = sourceLocationService.createSourceLocation(request, "SYSTEM");

        ApiResponse<SourceLocationResponse> response = ApiResponse.<SourceLocationResponse>builder()
                .message("Source location created successfully")
                .status(HttpStatus.CREATED.value())
                .data(sourceLocation)
                .build();

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<SourceLocationResponse>> updateSourceLocation(
            @PathVariable Long id,
            @Valid @RequestBody SourceLocationRequest request) {

        SourceLocationResponse sourceLocation = sourceLocationService.updateSourceLocation(id, request, "SYSTEM");

        ApiResponse<SourceLocationResponse> response = ApiResponse.<SourceLocationResponse>builder()
                .message("Source location updated successfully")
                .status(HttpStatus.OK.value())
                .data(sourceLocation)
                .build();

        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<ApiResponse<Page<SourceLocationResponse>>> getAllSourceLocations(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "ASC") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("DESC")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<SourceLocationResponse> sourceLocations = sourceLocationService.getAllSourceLocations(pageable);

        ApiResponse<Page<SourceLocationResponse>> response = ApiResponse.<Page<SourceLocationResponse>>builder()
                .message("Source locations retrieved successfully")
                .status(HttpStatus.OK.value())
                .data(sourceLocations)
                .build();

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SourceLocationResponse>> getSourceLocationById(@PathVariable Long id) {

        SourceLocationResponse sourceLocation = sourceLocationService.getSourceLocationById(id);

        ApiResponse<SourceLocationResponse> response = ApiResponse.<SourceLocationResponse>builder()
                .message("Source location retrieved successfully")
                .status(HttpStatus.OK.value())
                .data(sourceLocation)
                .build();

        return ResponseEntity.ok(response);
    }

    @GetMapping("/search")
    public ResponseEntity<ApiResponse<Page<SourceLocationResponse>>> searchSourceLocations(
            @RequestParam String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "ASC") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("DESC")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<SourceLocationResponse> sourceLocations = sourceLocationService.searchSourceLocations(query, pageable);

        ApiResponse<Page<SourceLocationResponse>> response = ApiResponse.<Page<SourceLocationResponse>>builder()
                .message("Source locations search completed")
                .status(HttpStatus.OK.value())
                .data(sourceLocations)
                .build();

        return ResponseEntity.ok(response);
    }

    @GetMapping("/status")
    public ResponseEntity<ApiResponse<Page<SourceLocationResponse>>> getSourceLocationsByStatus(
            @RequestParam Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "ASC") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("DESC")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<SourceLocationResponse> sourceLocations = sourceLocationService.getSourceLocationsByStatus(active, pageable);

        ApiResponse<Page<SourceLocationResponse>> response = ApiResponse.<Page<SourceLocationResponse>>builder()
                .message("Source locations filtered by status")
                .status(HttpStatus.OK.value())
                .data(sourceLocations)
                .build();

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteSourceLocation(@PathVariable Long id) {

        sourceLocationService.deleteSourceLocation(id, "SYSTEM");

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .message("Source location deleted successfully")
                .status(HttpStatus.OK.value())
                .data(null)
                .build();

        return ResponseEntity.ok(response);
    }
}