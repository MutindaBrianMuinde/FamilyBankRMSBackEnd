package co.ke.emtechhousee.emtr.Utils.GLBalances.DTO;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ManualBalanceSkippedRow {
    private int rowNumber;
    private String glNumber;
    private String reconDate;
    private String reason;
}
