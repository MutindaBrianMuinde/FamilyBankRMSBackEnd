package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReportLine {
    private String lineCode;
    private String displayName;
    private String glNumber;
    private String currencyCode;
    private BigDecimal rate;
    private BigDecimal debitAmount;
    private BigDecimal creditAmount;
    private BigDecimal usdDebitAmount;
    private BigDecimal usdCreditAmount;
    private String postingNarration;
    private String entryDirection;
    private Integer displayOrder;
    private Boolean isSeparator;
    private Boolean isTotal;
    private String groupName;
}
