package co.ke.emtechhousee.emtr.Utils.ApiPull.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiAttribute;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiHeader;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import lombok.Builder;
import lombok.Data;
import java.util.List;

@Data
@Builder
public class ApiConfigDTO {
    private GlMaintenance glMaintenance;
    private ReconFileConfig reconFileConfig;
    private SourceLocation sourceLocation;
    private List<ApiHeader> headers;
    private List<ApiAttribute> attributes;
}