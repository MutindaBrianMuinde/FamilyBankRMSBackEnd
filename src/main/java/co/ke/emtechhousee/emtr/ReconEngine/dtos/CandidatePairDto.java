package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class CandidatePairDto {
    private Transactions coreTransaction;
    private Transactions thirdPartyTransaction;
    private String matchingRuleName;
    private List<IdentifierResult> identifierResults = new ArrayList<>();
    private boolean perfectMatch;

    @Data
    @AllArgsConstructor
    public static class IdentifierResult {
        private String sourceColumn;
        private String destinationColumn;
        private Operator operator;
        private boolean matched;
        private String reason;
    }
}
