package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// API Header Request
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiHeaderRequest {

    @NotBlank(message = "Header name is required")
    private String headerName;

    @NotBlank(message = "Header value is required")
    private String headerValue;
}
