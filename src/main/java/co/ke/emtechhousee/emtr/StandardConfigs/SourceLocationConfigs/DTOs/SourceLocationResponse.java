package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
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
    @Sanitize
    private String localPath;
    @Sanitize
    private String remotePath;
//    @Sanitize
    private String hostname;
    private Integer port;
//    @Sanitize
    private String username;
    @Sanitize
    private String apiKey;

    private String query;

    private Boolean status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @Sanitize
    private String createdBy;
    @Sanitize
    private String updatedBy;

    private String databaseType;
    private String databaseName;
    private String collectionName;
    private String authDatabase;
    private List<String> fromEmails;
    private List<String> fileNames;
    private String  password;


    private ReconFileConfigSummary reconFileConfig;

    private Integer dateOffsetDays;

    private Boolean renameFilesEnabled;

    private Boolean postRenameMoveEnabled;

    private String stagingPath;
}