package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;

import java.util.Date;
import java.util.List;

public record ModuleNameIdDTO(Long id, String name, Long subsidiaryId, String subsidiaryName, ReconType reconType,
                               Date latestSuccessfulReconDate, List<GlNameIdDTO> gls) {
}
