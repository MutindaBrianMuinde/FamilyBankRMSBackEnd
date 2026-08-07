package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

    @Sanitize
    @NotBlank(message = "Header name is required")
    private String headerName;

    @Sanitize
    @NotBlank(message = "Header value is required")
    private String headerValue;

    @NotNull(message = "Source Location ID is required")
    private Long sourceLocationId;
}
