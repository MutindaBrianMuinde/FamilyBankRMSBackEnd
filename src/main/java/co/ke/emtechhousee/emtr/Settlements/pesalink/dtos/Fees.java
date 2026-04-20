package co.ke.emtechhousee.emtr.Settlements.pesalink.dtos;


import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
public class Fees {
    private String transferType;
    private BigDecimal feeAmount;
    private BigDecimal totalFeeAmount;
    private String participantName;
    private String pic;
    private Integer count;
}
