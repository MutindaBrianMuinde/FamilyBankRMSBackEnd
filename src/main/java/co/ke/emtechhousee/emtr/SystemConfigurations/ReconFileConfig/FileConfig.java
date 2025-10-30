package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig;

import lombok.AllArgsConstructor;
import lombok.Data;

@AllArgsConstructor
@Data
public class FileConfig {
    private String fileName;
    private String reconType;
    private String fileType;
    private String fileExtension;
    private String fileDateFormat;
    private String remoteFilePath;
    private String localFilePath;
}
