package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

@Data
@AllArgsConstructor
public class TransactionUploadSummary {

    private int totalTransactions;
    private BigDecimal totalDebit;
    private BigDecimal totalCredit;
    private BigDecimal glBalance;
}
