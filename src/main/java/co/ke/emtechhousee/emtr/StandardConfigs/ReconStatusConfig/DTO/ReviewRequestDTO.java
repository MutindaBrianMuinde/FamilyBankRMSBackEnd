package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ReviewRequestDTO {
    @NotNull(message = "Recon Status Id is required")
    private Long id;

    @NotNull(message = "Module Type Id is required")
    private Long moduleTypeId; //Used by Spring Security for module access control

    @NotNull(message = "Action is required")
    private ReviewAction action;

    private String reason;
}
