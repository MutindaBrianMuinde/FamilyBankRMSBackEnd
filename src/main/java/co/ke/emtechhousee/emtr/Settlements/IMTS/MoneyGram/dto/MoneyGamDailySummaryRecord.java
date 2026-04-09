package co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto;

import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class MoneyGamDailySummaryRecord {
    private Date        tranDate;
    private String      tranType;
    private Integer     tranCount;
    private BigDecimal  baseAmount;
    private BigDecimal  feeAmount;
    private BigDecimal  fxRevShare;
    private BigDecimal  commAmount;
    private BigDecimal  adjustments;
    private BigDecimal  totalAmount;
}
