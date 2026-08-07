package co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig.FileType;
import lombok.Data;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;

@Data
public class FileConfigDTO {
    
    private Long id;
    
    @NotNull(message = "GL Maintenance ID is required")
    private Long glMaintenanceId;

    private String glMaintenanceName; // For response
    private String glMaintenanceNumber; //For responses
    
    @NotNull(message = "File type is required")
    private FileType fileType;

    @NotNull(message = "Source type is required")
    private SourceType sourceType;
    
    @NotBlank(message = "File name is required")
    private String fileName;

    @NotNull(message = "File extension is required")
    private String fileExtension;
    
    private String fileDateFormat;

    private Boolean fileHasDate;

    private Boolean multipleBalances;
    
    private Boolean status;

    private Long sessionId;
    private String sessionName;
    
}