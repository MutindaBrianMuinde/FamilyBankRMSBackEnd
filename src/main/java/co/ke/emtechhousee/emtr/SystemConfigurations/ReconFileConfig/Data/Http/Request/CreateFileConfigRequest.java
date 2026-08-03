package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.Http.Request;


import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

@ToString
@Data
@AllArgsConstructor
@NoArgsConstructor
public class CreateFileConfigRequest {
    private String fileName;
    private String fileType;
    private String fileExtension;
    private String reconType;
    private String fileDateFormat;
    private String remoteFilePath;
    private String localFilePath;
}
