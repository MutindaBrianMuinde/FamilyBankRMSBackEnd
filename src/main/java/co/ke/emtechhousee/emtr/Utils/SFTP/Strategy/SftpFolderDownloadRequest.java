package co.ke.emtechhousee.emtr.Utils.SFTP.Strategy;

import lombok.Builder;
import lombok.Data;
import java.util.List;

@Data
@Builder
public class SftpFolderDownloadRequest {
    private Long sourceLocationId;
    private String dateStr;
    private String predefinedFolder;
    private boolean includeMonth = false;
    private String monthFormat;
    private boolean includeDateFolder = false;
    private List<String> folderOrder;
    private String fileType;
}