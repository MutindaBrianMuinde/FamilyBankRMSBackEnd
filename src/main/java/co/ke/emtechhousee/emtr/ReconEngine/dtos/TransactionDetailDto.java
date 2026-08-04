package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransactionDetailDto {
    private Long transactionId;
    private String rrn;
    private String tranId;
    private BigDecimal tranAmount;
    private String tranType;
    private String statementAccount;
    private String glAccount;
    private String customerAccount;
    private SourceType source;
    private Date transactionDate;
    private String status;

}
