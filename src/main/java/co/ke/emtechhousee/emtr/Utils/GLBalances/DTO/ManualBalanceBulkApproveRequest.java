package co.ke.emtechhousee.emtr.Utils.GLBalances.DTO;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import lombok.Data;

@Data
public class ManualBalanceBulkApproveRequest {
    @NotEmpty(message = "ids must not be empty")
    private List<Long> ids;
}
