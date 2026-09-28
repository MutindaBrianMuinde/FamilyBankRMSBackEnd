package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.AttributeType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.BodyType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation.TargetType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.AuthType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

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


    private String username;

    private String password;

    @Sanitize
    private String clientId;

    private String clientSecret;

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

    private BodyType bodyType;

    private String httpMethod;

    private String protocol;

    private String responseFormat;

    private String responseDataPath;

    private String tokenPath;

    private AuthType authType;

    private TargetType targetType;

    private List<ApiHeaderRequestDto> apiHeaders;
    
    private List<ApiAttributeRequestDto> apiAttributes;

    private List<String> fileNames;

    private List<String> fromEmails;

    private Integer dateOffsetDays;

    private Boolean renameFilesEnabled;

    private Boolean postRenameMoveEnabled;

    private String stagingPath;

}
