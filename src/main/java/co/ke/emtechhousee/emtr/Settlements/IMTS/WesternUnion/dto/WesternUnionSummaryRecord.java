package co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto;

import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class WesternUnionSummaryRecord {

    private Date settlementSummaryDate;
    private BigDecimal principleAmountUsd;
    private BigDecimal chargesAmountUsd;
    private BigDecimal fxAmountUsd;
    private BigDecimal principleAmountLoc;
    private BigDecimal chargesAmountLoc;
    private BigDecimal fxAmountLoc;
}
