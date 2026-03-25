package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class SourceLocationConfigDTO {
    private String localPath;
    private String fileDateFormat;
}
