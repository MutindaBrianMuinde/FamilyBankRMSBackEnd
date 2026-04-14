package co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto;

import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class WesternUnionActivityRecord {
    private Date tranDate;
    private String mtcn;
    private String tranType;
    private String terminalId;
    private String account;
    private BigDecimal baseAmount;
    private BigDecimal feeAmount;
    private BigDecimal taxAmount;

    /**
     * Derived at settlement time by {@code WesternUnionSettlementEngine}.
     * <ul>
     *   <li>Pay  ("P") : {@code baseAmount}</li>
     *   <li>Send ("S") : {@code baseAmount + feeAmount + taxAmount}</li>
     * </ul>
     * Sign is preserved as-is from the source file (reversals may be negative).
     */
    private BigDecimal settlementAmount;

    private String remarks;
}
