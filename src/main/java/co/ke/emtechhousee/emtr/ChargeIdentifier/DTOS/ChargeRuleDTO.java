package co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import lombok.Data;

@Data
public class ChargeRuleDTO {
    private String field;
    private Operator operator;
    private String value;
}

