package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.ranges;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Entity
@NoArgsConstructor
@AllArgsConstructor
public class RmRanges {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private BigDecimal lowerLimit;
    private BigDecimal upperLimit;

    //for percentage type
    private BigDecimal bankShare;
    private BigDecimal agentShare;

    //for fixed value type
    private BigDecimal fixedShare;
}
