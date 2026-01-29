package co.ke.emtechhousee.emtr.ManualExecution.DTO;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
public class TransactionPairResponseDTO {

    private Long id;


    private String leftRrn;
    private String leftTranParticular;
    private String leftTranType;
    private BigDecimal leftTranAmount;

    private String rightRrn;
    private String rightTranParticular;
    private String rightTranType;
    private BigDecimal rightTranAmount;
}

