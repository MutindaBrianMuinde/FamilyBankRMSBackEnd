package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.ModuleResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType.ProcessType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data

public class ModuleTypeResponseDTO {
    private Long id;
    private String moduleName;
    private Boolean status;
    private Boolean isThirdPartyCombinedFiles;
    private Boolean isCoreCombinedFiles;
    private Boolean hasManyToManyMatching;
    private Boolean hasManyToManyManualMatching;
    private Boolean byPassNormalMatching;
    private Boolean glNumberMatchWithStatementAccount;
    private Boolean varianceCheck;
    private Boolean autoBalanceMatching;
    private Boolean autoCleanDuplicates;
    private Boolean scanCoreFiles;
    private Boolean hasSourceBalance;
    private Boolean hasDestBalance;
    private Boolean hasBridgeFile;
    private Boolean openManualMatching;
    private Boolean skipBalanceCarryForward;
    private Boolean autoPosting;
    private Boolean postingFile;
    private ProcessType processType;
    private ReconType reconType;
    private Long subsidiaryId;
    private String subsidiaryName;
    private List<ModuleResponse> glMaintenances = new ArrayList<>();
    private Boolean hasSessions;
    private List<ModuleSessionResponseDTO> sessions = new ArrayList<>();
    private Boolean postVarianceCheck;
    private Boolean creditAmortizationEnabled;
    private Boolean amortizeCredits;

}
