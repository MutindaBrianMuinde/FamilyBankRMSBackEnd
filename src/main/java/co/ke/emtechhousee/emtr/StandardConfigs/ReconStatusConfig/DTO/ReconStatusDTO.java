package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus.RuleCategory;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus.OperationType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ReconStatusDTO {
    private Long id;

    @NotBlank(message = "Status Name is required")
    private String statusName;

    @NotBlank(message = "Reason is required")
    private String reason;

    @NotNull(message = "Operation Type is required")
    private OperationType operationType;

    @NotNull(message = "Transaction Category is required")
    private RuleCategory ruleCategory;

    @NotBlank(message = "Field A is required")
    private String fieldA;

    @NotBlank(message = "Operator is required")
    private String operator;

    private String fieldB;

    private String literalValue;

    @NotNull(message = "Priority is required")
    private Integer priority;

    @NotNull(message = "Module Type Id is required")
    private Long moduleTypeId;
}
