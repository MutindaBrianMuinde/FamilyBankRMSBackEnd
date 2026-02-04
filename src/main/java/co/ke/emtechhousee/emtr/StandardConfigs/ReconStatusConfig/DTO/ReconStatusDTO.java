package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ReconStatusDTO {
    private Long id;

    @NotBlank(message = "Status Name is required")
    private String statusName;

    @NotBlank(message = "Reason is required")
    private String reason;

    @NotNull(message = "Priority is required")
    private Integer priority;

    private Boolean isCarriedForward = false;

    private Boolean hasManualMatching = false;

    private Boolean isUsedToProcessOtherStatuses = false;

    @NotNull(message = "Module Type Id is required")
    private Long moduleTypeId;

    @NotEmpty(message = "At least one condition is required")
    @Valid
    private List<StatusConditionDTO> conditions;
}
