package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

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
    private String headerName;
    private String headerValue;
}
