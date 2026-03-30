package co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto;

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
    private String remarks;
}
