package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.AttributeType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

// Request DTO
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourceLocationRequest {

    @NotNull(message = "Source type is required")
    private SourceType sourceType;

    private String localPath;
    private String remotePath;
    private String hostname;
    private Integer port;
    private String username;
    private String password;
    private String apiKey;
    private String query;
    private Boolean status;

    @NotNull(message = "Recon file config ID is required")
    private Long reconFileConfigId;

    private List<ApiHeaderRequest> apiHeaders;
    private List<ApiAttributeRequest> apiAttributes;
}

