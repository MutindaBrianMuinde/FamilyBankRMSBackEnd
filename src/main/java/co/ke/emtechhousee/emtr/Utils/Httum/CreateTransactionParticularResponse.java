package co.ke.emtechhousee.emtr.Utils.Httum;

import lombok.*;

import java.io.Serializable;
import java.time.LocalDate;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class CreateTransactionParticularResponse implements Serializable {
    private boolean success;
    private String message;
    private String creditAccount;
    private String debitAccount;
    private java.math.BigDecimal amount;
    private String source;
    private LocalDate tranDate;
    private LocalDate valueDate;
    private String reference;
    private String narration;
}
