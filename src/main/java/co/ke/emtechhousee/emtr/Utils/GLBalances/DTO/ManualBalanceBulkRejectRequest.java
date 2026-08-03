package co.ke.emtechhousee.emtr.Utils.GLBalances.DTO;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import lombok.Data;

@Data
public class ManualBalanceBulkRejectRequest {
    @NotEmpty(message = "ids must not be empty")
    private List<Long> ids;

    @NotBlank(message = "reason is required")
    private String reason;
}
