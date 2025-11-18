package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class SubsidiaryRequestDTO {
    @NotBlank(message = "Subsidiary name is required")
    private String subsidiaryName;
    @NotBlank(message = "Code is required")
    @Pattern(regexp = "^[a-zA-Z0-9]+$",
            message = "Error")
    private String subsidiaryCode;
    @NotBlank(message = "Short name is required")
    @Size(max = 5, message = "Short name cannot exceed 5 characters")
    private String shortName;
    private Boolean status = true;
}
