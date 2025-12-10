package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.LinkedHashMap;
import java.util.Map;

@Getter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class MatchedPair {
    private Long coreTransactionId;
    private Long thirdPartyTransactionId;
    private String rrn;
    private String amount;
    private String ruleUsed;
    private String matchedAt;
    private Map<String, Object> matchedFields;

    public static MatchedPair from(Transactions core, Transactions tp, String ruleName) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("RRN", core.getRrn());
        fields.put("AMOUNT", core.getTranAmount() != null ? core.getTranAmount().toPlainString() : "0");
        fields.put("RULE", ruleName);

        return MatchedPair.builder()
                .coreTransactionId(core.getId())
                .thirdPartyTransactionId(tp.getId())
                .rrn(core.getRrn())
                .amount(core.getTranAmount() != null ? core.getTranAmount().toPlainString() : "0")
                .ruleUsed(ruleName)
                .matchedAt(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(core.getMatchDate()))
                .matchedFields(fields)
                .build();
    }
}
