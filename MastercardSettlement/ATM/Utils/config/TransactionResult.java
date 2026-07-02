package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransactionResult {
    private String queryKey;
    private String countryCode;
    private String transactionType;
    private String currencyCode;
    private BigDecimal amount;
    private BigDecimal fee;
    private Integer count;
    private String direction;
    private String status;
}
