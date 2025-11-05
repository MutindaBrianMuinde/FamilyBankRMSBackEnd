package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiHeaderRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiHeaderResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service.ApiHeaderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/api-headers")
@RequiredArgsConstructor
public class ApiHeaderController {

    private final ApiHeaderService apiHeaderService;

    @PostMapping("/source-location/{sourceLocationId}")
    public ResponseEntity<ApiResponse<ApiHeaderResponse>> createApiHeader(
            @PathVariable Long sourceLocationId,
            @Valid @RequestBody ApiHeaderRequest request) {

        ApiHeaderResponse header = apiHeaderService.createApiHeader(sourceLocationId, request);

        ApiResponse<ApiHeaderResponse> response = ApiResponse.<ApiHeaderResponse>builder()
                .message("API header created successfully")
                .status(HttpStatus.CREATED.value())
                .data(header)
                .build();

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ApiHeaderResponse>> updateApiHeader(
            @PathVariable Long id,
            @Valid @RequestBody ApiHeaderRequest request) {

        ApiHeaderResponse header = apiHeaderService.updateApiHeader(id, request);

        ApiResponse<ApiHeaderResponse> response = ApiResponse.<ApiHeaderResponse>builder()
                .message("API header updated successfully")
                .status(HttpStatus.OK.value())
                .data(header)
                .build();

        return ResponseEntity.ok(response);
    }

    @GetMapping("/source-location/{sourceLocationId}")
    public ResponseEntity<ApiResponse<List<ApiHeaderResponse>>> getHeadersBySourceLocation(
            @PathVariable Long sourceLocationId) {

        List<ApiHeaderResponse> headers = apiHeaderService.getHeadersBySourceLocation(sourceLocationId);

        ApiResponse<List<ApiHeaderResponse>> response = ApiResponse.<List<ApiHeaderResponse>>builder()
                .message("API headers retrieved successfully")
                .status(HttpStatus.OK.value())
                .data(headers)
                .build();

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteApiHeader(@PathVariable Long id) {

        apiHeaderService.deleteApiHeader(id);

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .message("API header deleted successfully")
                .status(HttpStatus.OK.value())
                .data(null)
                .build();

        return ResponseEntity.ok(response);
    }
}