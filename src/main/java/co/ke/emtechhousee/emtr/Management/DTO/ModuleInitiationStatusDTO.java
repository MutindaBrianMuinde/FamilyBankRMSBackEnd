package co.ke.emtechhousee.emtr.Management.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ModuleInitiationStatusDTO {
    private Long moduleTypeId;
    private String moduleName;
    private ReconType reconType;
    private boolean initiated;
    // initiated=true: whoever completed the run on reconDate. initiated=false: whoever holds
    // INITIALIZE_RECONCILIATION for this module and could start it.
    private List<AssigneeDTO> assignedTo;
}
