package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiAttributeRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiAttributeResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service.ApiAttributeService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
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

    @PostMapping("/create")
    public ResponseEntity<ApiResponse<ApiAttributeResponse>> createApiAttribute(
            @Valid @RequestBody ApiAttributeRequest request) {

        ApiAttributeResponse attribute = apiAttributeService.createApiAttribute(request);
        ApiResponse<ApiAttributeResponse> response = ResponseBuilder.success(
                attribute,
                "API attribute created successfully"
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/update/{id}")
    public ResponseEntity<ApiResponse<ApiAttributeResponse>> updateApiAttribute(
            @PathVariable Long id,
            @Valid @RequestBody ApiAttributeRequest request) {

        ApiAttributeResponse attribute = apiAttributeService.updateApiAttribute(id, request);
        ApiResponse<ApiAttributeResponse> response = ResponseBuilder.success(
                attribute,
                "API attribute updated successfully"
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<List<ApiAttributeResponse>>> getAttributesBySourceLocation(
            @PathVariable Long id) {

        List<ApiAttributeResponse> attributes = apiAttributeService.getAttributesById(id);
        ApiResponse<List<ApiAttributeResponse>> response = ResponseBuilder.success(
                attributes,
                "API attributes retrieved successfully"
        );

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteApiAttribute(@PathVariable Long id) {

        apiAttributeService.deleteApiAttribute(id);
        ApiResponse<Void> response = ResponseBuilder.success(null, "API attribute deleted successfully");

        return ResponseEntity.ok(response);
    }
}