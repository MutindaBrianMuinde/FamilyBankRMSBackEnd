package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.*;
import javax.persistence.*;

@Entity
@Table(name = "mc_calculation_config")
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
public class CalculationConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String calculationKey;

    private String displayName;

    @Column(length = 500)
    private String description;

    @Lob
    @Column(nullable = false)
    private String formula;

    @Column(length = 2000)
    private String queryKeys;

    @Enumerated(EnumType.STRING)
    private ResultType resultType;

    @Enumerated(EnumType.STRING)
    private EntryDirection entryDirection;

    private Boolean absoluteValue = false;
    private Boolean conditionalSign = false;
    private String conditionalSignField;

    private Boolean active = true;

    public enum ResultType {
        AMOUNT, RATE, PERCENTAGE, COUNT
    }

    public enum EntryDirection {
        DEBIT, CREDIT, CONDITIONAL
    }
}
