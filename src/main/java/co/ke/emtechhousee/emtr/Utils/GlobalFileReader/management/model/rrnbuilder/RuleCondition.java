package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder;


import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.ConditionOperator;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.*;

import java.io.Serializable;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RuleCondition implements Serializable {
    private Integer col;
    
    // XML path for condition evaluation
    private String xmlPath;

    @Enumerated(EnumType.STRING)
    private ConditionOperator operator;

    private String value;

    @Column(name = "case_sensitive")
    private Boolean caseSensitive = false;
}
