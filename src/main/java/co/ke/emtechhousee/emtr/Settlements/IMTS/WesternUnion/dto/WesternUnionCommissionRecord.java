package co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto;

import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class WesternUnionCommissionRecord {
    private Date tranDate;
    private String account;
    private String branchCode;
    private BigDecimal shareOfFX;
    private BigDecimal shareOfCharges;
    private BigDecimal totalCommission;
}
