package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;
import java.util.List;

@Data
public class TransactionPairIdentifierUpdateRequest {

    private Long id; // null = new identifier
    private Operator operator;
    private String sourceColumn;
    private String destinationColumn;
    private String value;
    private Integer group;
    private Boolean status;
}
