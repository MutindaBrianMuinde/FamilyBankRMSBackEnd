package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.NoArgsConstructor;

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
    private Boolean glNumberMatchWithStatementAccount = false;
}
