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
    private String leftTranAmount;
    private String rightRrn;
    private String rightTranParticular;
    private String rightTranType;
    private String rightTranAmount;
    private String status;
    private String reason;
    private String action;
    private String requestedBy;
    private String reviewedBy;
    private String correspondingTransactionId;
    private String requestedAt;
    private String reviewedAt;
    private String reconDate;
}
