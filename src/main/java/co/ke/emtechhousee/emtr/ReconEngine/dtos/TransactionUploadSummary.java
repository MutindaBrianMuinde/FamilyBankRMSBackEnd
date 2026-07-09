package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.SkippedRow;
import java.math.BigDecimal;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class TransactionUploadSummary {
    private int totalTransactions;
    private BigDecimal totalDebit;
    private BigDecimal totalCredit;
    private BigDecimal glBalance;
    private String message;
    private List<SkippedRow> skippedRows;  // ← was SkippedRow
}