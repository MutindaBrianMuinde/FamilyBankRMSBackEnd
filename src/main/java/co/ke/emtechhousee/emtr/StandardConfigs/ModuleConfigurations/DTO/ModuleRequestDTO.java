package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType.ProcessType;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
public class ModuleRequestDTO {

    @NotBlank(message = "Module name is required")
    @Pattern(
        regexp = "^[a-zA-Z0-9 _-]+$",
        message = "Module name can only contain letters, numbers, spaces, underscores, or hyphens!"
    )
    private String moduleName;
    private Boolean status = true;
    private Boolean isThirdPartyCombinedFiles = false;
    private Boolean isCoreCombinedFiles = false;
    private Boolean hasManyToManyMatching = false;
    private Boolean hasManyToManyManualMatching = false;
    private Boolean byPassNormalMatching = false;
    private Boolean autoBalanceMatching = false;
    private Boolean autoCleanDuplicates = false;
    private Boolean scanCoreFiles = false;
    private Boolean glNumberMatchWithStatementAccount = false;
    private Boolean hasVarianceCheck = false;
    private Boolean hasSourceBalance = false;
    private Boolean hasDestBalance = false;
    private Boolean autoPosting = false;
    private Boolean postingFile = false;
    private Boolean hasBridgeFile = false;
    private Boolean openManualMatching = false;

    private Boolean hasSessions = false;

    private List<ModuleSessionRequestDTO> sessions;


    @NotNull(message = "Process Type is required")
    private ProcessType processType;

    @NotNull(message = "Recon Type is required")
    private ReconType reconType;

    @NotNull(message = "Subsidiary ID is required")
    private Long subsidiaryId;
    private Boolean postVarianceCheck;
    private Boolean creditAmortizationEnabled = false;
    private Boolean amortizeCredits = false;
    private Boolean skipBalanceCarryForward = false;

}
