package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiAttributeRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiAttributeResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service.ApiAttributeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/api-attributes")
@RequiredArgsConstructor
public class ApiAttributeController {

    private final ApiAttributeService apiAttributeService;

    @PostMapping("/source-location/{sourceLocationId}")
    public ResponseEntity<ApiResponse<ApiAttributeResponse>> createApiAttribute(
            @PathVariable Long sourceLocationId,
            @Valid @RequestBody ApiAttributeRequest request) {

        ApiAttributeResponse attribute = apiAttributeService.createApiAttribute(sourceLocationId, request);

        ApiResponse<ApiAttributeResponse> response = ApiResponse.<ApiAttributeResponse>builder()
                .message("API attribute created successfully")
                .status(HttpStatus.CREATED.value())
                .data(attribute)
                .build();

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ApiAttributeResponse>> updateApiAttribute(
            @PathVariable Long id,
            @Valid @RequestBody ApiAttributeRequest request) {

        ApiAttributeResponse attribute = apiAttributeService.updateApiAttribute(id, request);

        ApiResponse<ApiAttributeResponse> response = ApiResponse.<ApiAttributeResponse>builder()
                .message("API attribute updated successfully")
                .status(HttpStatus.OK.value())
                .data(attribute)
                .build();

        return ResponseEntity.ok(response);
    }

    @GetMapping("/source-location/{sourceLocationId}")
    public ResponseEntity<ApiResponse<List<ApiAttributeResponse>>> getAttributesBySourceLocation(
            @PathVariable Long sourceLocationId) {

        List<ApiAttributeResponse> attributes = apiAttributeService.getAttributesBySourceLocation(sourceLocationId);

        ApiResponse<List<ApiAttributeResponse>> response = ApiResponse.<List<ApiAttributeResponse>>builder()
                .message("API attributes retrieved successfully")
                .status(HttpStatus.OK.value())
                .data(attributes)
                .build();

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteApiAttribute(@PathVariable Long id) {

        apiAttributeService.deleteApiAttribute(id);

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .message("API attribute deleted successfully")
                .status(HttpStatus.OK.value())
                .data(null)
                .build();

        return ResponseEntity.ok(response);
    }
}
