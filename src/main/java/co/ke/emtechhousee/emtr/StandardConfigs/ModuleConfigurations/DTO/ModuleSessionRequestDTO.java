package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ModuleSessionRequestDTO {
    @NotBlank(message = "Session name is required")
    private String sessionName;

    @NotNull(message = "Session order is required")
    @Min(value = 1, message = "Session order must be at least 1")
    private Integer sessionOrder;
}
