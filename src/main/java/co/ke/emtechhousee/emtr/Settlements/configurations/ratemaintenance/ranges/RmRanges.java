package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.ranges;

import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.RateMaintenance;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@Table(name = "rm_ranges")
public class RmRanges {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rate_maintenance_id", nullable = false)
    private RateMaintenance rateMaintenance;

    @Column(name = "lower_limit", nullable = false, precision = 19, scale = 4)
    private BigDecimal lowerLimit;

    @Column(name = "upper_limit", nullable = false, precision = 19, scale = 4)
    private BigDecimal upperLimit;

    @Column(name = "bank_share", precision = 19, scale = 4)
    private BigDecimal bankShare;

    @Column(name = "agent_share", precision = 19, scale = 4)
    private BigDecimal agentShare;

    @Column(name = "fixed_share", precision = 19, scale = 4)
    private BigDecimal fixedShare;
}
