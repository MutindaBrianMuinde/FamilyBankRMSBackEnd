package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class SourceLocationFileConfigDTO extends SourceLocationConfigDTO {
    private String fileName;

    public SourceLocationFileConfigDTO(String localPath, String fileName, String fileDateFormat) {
        super(localPath, fileDateFormat);
        this.fileName = fileName;
    }
}
