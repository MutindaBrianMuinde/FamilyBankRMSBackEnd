package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType.ProcessType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType.ReconType;
import lombok.Data;

@Data
public class ModuleTypeResponseDTO {
    private Long id;
    private String moduleName;
    private Boolean status;
    private Boolean isThirdPartyCombinedFiles;
    private Boolean isCoreCombinedFiles;
    private Boolean hasManyToManyMatching;
    private Boolean glNumberMatchWithStatementAccount;
    private Boolean varianceCheck;
    private Boolean hasSourceBalance;
    private Boolean hasDestBalance;
    private Boolean autoPosting;
    private Boolean postingFile;
    private ProcessType processType;
    private ReconType reconType;

    // flatten subsidiary
    private Long subsidiaryId;
    private String subsidiaryName;
}
