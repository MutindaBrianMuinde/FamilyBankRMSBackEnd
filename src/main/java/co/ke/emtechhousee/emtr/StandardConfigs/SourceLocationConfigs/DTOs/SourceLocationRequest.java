package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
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

    @Sanitize
    private String localPath;
    @Sanitize
    private String remotePath;
    @Sanitize
    private String hostname;
    private Integer port;
    @Sanitize
    private String username;

    private String password;
    @Sanitize
    private String apiKey;
    private String query;

    private Boolean status;

    @NotNull(message = "Recon file config ID is required")
    private Long reconFileConfigId;

    @Sanitize
    private String databaseType;
    @Sanitize
    private String databaseName;
    @Sanitize
    private String collectionName;
    @Sanitize
    private String authDatabase;

    private List<ApiHeaderRequest> apiHeaders;
    private List<ApiAttributeRequest> apiAttributes;
}