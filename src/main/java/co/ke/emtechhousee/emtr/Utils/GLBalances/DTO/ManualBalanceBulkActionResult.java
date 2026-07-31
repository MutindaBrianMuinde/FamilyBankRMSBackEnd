package co.ke.emtechhousee.emtr.Utils.GLBalances.DTO;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ManualBalanceBulkActionResult {
    private int totalRequested;
    private int totalSucceeded;
    private int totalFailed;
    private String message;
    private List<ManualBalanceBulkActionFailure> failures;
}
