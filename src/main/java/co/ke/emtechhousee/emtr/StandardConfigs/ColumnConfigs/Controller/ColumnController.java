package co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs.ApiResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs.ColumnRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs.ColumnResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Service.ColumnService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/columns")
@RequiredArgsConstructor
public class ColumnController {

    private final ColumnService columnService;

    @PostMapping
    public ResponseEntity<ApiResponse<ColumnResponse>> createColumn(
            @Valid @RequestBody ColumnRequest request) {

        ColumnResponse column = columnService.createColumn(request, "SYSTEM");

        ApiResponse<ColumnResponse> response = ApiResponse.<ColumnResponse>builder()
                .message("Column created successfully")
                .status(HttpStatus.CREATED.value())
                .data(column)
                .build();

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ColumnResponse>> updateColumn(
            @PathVariable Long id,
            @Valid @RequestBody ColumnRequest request) {

        ColumnResponse column = columnService.updateColumn(id, request, "SYSTEM");

        ApiResponse<ColumnResponse> response = ApiResponse.<ColumnResponse>builder()
                .message("Column updated successfully")
                .status(HttpStatus.OK.value())
                .data(column)
                .build();

        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ColumnResponse>>> getAllColumns() {

        List<ColumnResponse> columns = columnService.getAllColumns();

        ApiResponse<List<ColumnResponse>> response = ApiResponse.<List<ColumnResponse>>builder()
                .message("Columns retrieved successfully")
                .status(HttpStatus.OK.value())
                .data(columns)
                .build();

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteColumn(@PathVariable Long id) {

        columnService.deleteColumn(id, "SYSTEM");

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .message("Column deleted successfully")
                .status(HttpStatus.OK.value())
                .data(null)
                .build();

        return ResponseEntity.ok(response);
    }
}