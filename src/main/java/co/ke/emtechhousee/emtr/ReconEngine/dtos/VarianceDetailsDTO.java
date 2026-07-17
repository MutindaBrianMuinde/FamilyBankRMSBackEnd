package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Date;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class VarianceDetailsDTO {
    private BigDecimal sourceClosingBalance;
    private BigDecimal destinationClosingBalance;
    private BigDecimal netVariance;
    private Date reconDate;
    private String branchCode;
    private String currencyCode;
}
