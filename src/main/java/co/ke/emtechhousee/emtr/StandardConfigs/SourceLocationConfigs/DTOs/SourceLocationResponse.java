package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

// Response DTO
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourceLocationResponse {

    private Long id;
    private SourceType sourceType;
    private String localPath;
    private String remotePath;
    private String hostname;
    private Integer port;
    private String username;
    private String apiKey;
    private String query;
    private Boolean status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String createdBy;
    private String updatedBy;
    private ReconFileConfigSummary reconFileConfig;
    private List<ApiHeaderResponse> apiHeaders;
    private List<ApiAttributeResponse> apiAttributes;
}
