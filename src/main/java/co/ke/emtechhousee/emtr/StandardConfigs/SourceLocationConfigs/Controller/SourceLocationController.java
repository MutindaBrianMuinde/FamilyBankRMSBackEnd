package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service.SourceLocationService;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service.DatabaseTransactionExportService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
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
    private final DatabaseTransactionExportService dbExportService;

    @PostMapping
    public ResponseEntity<ApiResponse<SourceLocationResponse>> createSourceLocation(
            @Valid @RequestBody SourceLocationRequest request) {

        SourceLocationResponse sourceLocation = sourceLocationService.createSourceLocation(request, "SYSTEM");
        ApiResponse<SourceLocationResponse> response = ResponseBuilder.success(
                sourceLocation,
                "Source location created successfully"
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<SourceLocationResponse>> updateSourceLocation(
            @PathVariable Long id,
            @Valid @RequestBody SourceLocationRequest request) {

        SourceLocationResponse sourceLocation = sourceLocationService.updateSourceLocation(id, request, "SYSTEM");
        ApiResponse<SourceLocationResponse> response = ResponseBuilder.success(
                sourceLocation,
                "Source location updated successfully"
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<ApiResponse<?>> getAllSourceLocations(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "ASC") String direction) {

        Sort sort = direction.equalsIgnoreCase("DESC")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<SourceLocationResponse> sourceLocations = sourceLocationService.getAllSourceLocations(pageable);

        ApiResponse<?> response = ResponseBuilder.paged(
                sourceLocations.getContent(),
                sourceLocations.getNumber(),
                sourceLocations.getTotalElements(),
                sourceLocations.getTotalPages(),
                "Source locations retrieved successfully"
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SourceLocationResponse>> getSourceLocationById(@PathVariable Long id) {

        SourceLocationResponse sourceLocation = sourceLocationService.getSourceLocationById(id);
        ApiResponse<SourceLocationResponse> response = ResponseBuilder.success(
                sourceLocation,
                "Source location retrieved successfully"
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/search")
    public ResponseEntity<ApiResponse<?>> searchSourceLocations(
            @RequestParam String searchValue,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "ASC") String direction) {

        Sort sort = direction.equalsIgnoreCase("DESC")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<SourceLocationResponse> sourceLocations = sourceLocationService.searchSourceLocations(searchValue, pageable);

        ApiResponse<?> response = ResponseBuilder.paged(
                sourceLocations.getContent(),
                sourceLocations.getNumber(),
                sourceLocations.getTotalElements(),
                sourceLocations.getTotalPages(),
                "Source locations search completed"
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/status")
    public ResponseEntity<ApiResponse<?>> getSourceLocationsByStatus(
            @RequestParam Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "ASC") String direction) {

        Sort sort = direction.equalsIgnoreCase("DESC")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<SourceLocationResponse> sourceLocations = sourceLocationService.getSourceLocationsByStatus(active, pageable);

        ApiResponse<?> response = ResponseBuilder.paged(
                sourceLocations.getContent(),
                sourceLocations.getNumber(),
                sourceLocations.getTotalElements(),
                sourceLocations.getTotalPages(),
                "Source locations filtered by status"
        );

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteSourceLocation(@PathVariable Long id) {

        sourceLocationService.deleteSourceLocation(id, "SYSTEM");
        ApiResponse<Void> response = ResponseBuilder.success(null, "Source location deleted successfully");

        return ResponseEntity.ok(response);
    }

    @GetMapping("/db-export/{id}/{date}")
    public String dbExport(@PathVariable Long id, @PathVariable String date) {
        dbExportService.processAndExportDatabaseTransactions(id, date);
        return "Export done!";
    } 
}