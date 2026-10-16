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
    // Most recent COMPLETED run on or before reconDate — null if the module has never been run.
    private String lastInitiatedDate;
    // Days between lastInitiatedDate and reconDate — null when lastInitiatedDate is null.
    private Long daysSinceLastInitiated;
    // Retry count of the latest attempt (any status) on or before reconDate — null if never attempted.
    private Long retryCount;
    // Populated only when the latest attempt's status is FAILED; null otherwise.
    private String failureReason;
}
