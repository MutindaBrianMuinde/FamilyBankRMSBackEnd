package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import java.math.BigDecimal;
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
}
