package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.ReconFileConfig;

import lombok.*;

import java.io.Serializable;

@ToString
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class FileConfigDetails implements Serializable {
    @Builder.Default
    private String fileName = null;

    @Builder.Default
    private String fileType = null;

    @Builder.Default
    private String fileExtension = null;

    @Builder.Default
    private String reconType = null;

    @Builder.Default
    private String fileDateFormat = null;

    @Builder.Default
    private String remoteFilePath = null;

    @Builder.Default
    private String localFilePath = null;
}
