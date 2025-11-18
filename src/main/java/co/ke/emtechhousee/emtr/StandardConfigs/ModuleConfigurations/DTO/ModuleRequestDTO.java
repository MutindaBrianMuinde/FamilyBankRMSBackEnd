package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ModuleRequestDTO {

    @NotBlank(message = "Module name is required")
    @Pattern(regexp = "^[a-zA-Z0-9]+$",
            message = "Module name must not contain special characters or spaces!!")
    private String moduleName;
    private Boolean status = true;
}
