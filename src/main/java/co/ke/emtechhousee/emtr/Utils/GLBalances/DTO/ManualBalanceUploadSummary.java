package co.ke.emtechhousee.emtr.Utils.GLBalances.DTO;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ManualBalanceUploadSummary {
    private int totalRows;
    private int totalProcessed;
    private int totalSkipped;
    private Double totalOpeningBalance;
    private Double totalClosingBalance;
    private String message;
    private List<ManualBalanceSkippedRow> skippedRows;
}
