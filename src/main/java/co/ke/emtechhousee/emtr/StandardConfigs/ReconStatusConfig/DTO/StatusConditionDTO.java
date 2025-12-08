package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class StatusConditionDTO {
    private Long id;

    @NotNull(message = "Sequence Order is required")
    private Integer sequenceOrder;

    @NotNull(message = "Operation Type is required")
    private ReconStatus.OperationType operationType;

    @NotNull(message = "Condition Category is required")
    private ReconStatus.ConditionCategory conditionCategory;

    @NotBlank(message = "Field A is required")
    private String fieldA;

    @NotBlank(message = "Operator is required")
    private String operator;

    private String fieldB;

    private String literalValue;
}
