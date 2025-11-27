package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// API Header Response
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiHeaderResponse {

    private Long id;
    @Sanitize
    private String headerName;
    @Sanitize
    private String headerValue;
    private Long sourceLocationId;
}
