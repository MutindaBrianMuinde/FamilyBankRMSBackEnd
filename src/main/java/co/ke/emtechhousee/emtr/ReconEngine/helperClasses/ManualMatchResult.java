package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualMatchResult {
    private Long glId;
    private String glName;
    private Integer matchedCoreTransactions;
    private Integer matchedThirdPartyTransactions;
    private BigDecimal variance;
    private Date matchDate;
    private String matchedBy;
    private Boolean success;
    private String message;
}
