package co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs.ColumnRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs.ColumnResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Service.ColumnService;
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
@RequestMapping("/api/v1/columns")
@RequiredArgsConstructor
public class ColumnController {

    private final ColumnService columnService;

    @PostMapping
    public ResponseEntity<ApiResponse<ColumnResponse>> createColumn(
            @Valid @RequestBody ColumnRequest request) {

        ColumnResponse column = columnService.createColumn(request, "SYSTEM");
        ApiResponse<ColumnResponse> response = ResponseBuilder.success(
                column,
                "Column created successfully"
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ColumnResponse>> updateColumn(
            @PathVariable Long id,
            @Valid @RequestBody ColumnRequest request) {

        ColumnResponse column = columnService.updateColumn(id, request, "SYSTEM");
        ApiResponse<ColumnResponse> response = ResponseBuilder.success(
                column,
                "Column updated successfully"
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<ApiResponse<?>> getAllColumns(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "ASC") String direction) {

        Sort sort = direction.equalsIgnoreCase("DESC")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<ColumnResponse> columns = columnService.getAllColumns(pageable);

        ApiResponse<?> response = ResponseBuilder.paged(
                columns.getContent(),
                columns.getNumber(),
                columns.getTotalElements(),
                columns.getTotalPages(),
                "Columns retrieved successfully"
        );

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteColumn(@PathVariable Long id) {

        columnService.deleteColumn(id, "SYSTEM");
        ApiResponse<Void> response = ResponseBuilder.success(null, "Column deleted successfully");

        return ResponseEntity.ok(response);
    }
}