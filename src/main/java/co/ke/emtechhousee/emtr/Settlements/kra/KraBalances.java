package co.ke.emtechhousee.emtr.Settlements.kra;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Builder
public class KraBalances {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private BigDecimal fblBalance;

    private BigDecimal customsBalance;

    private BigDecimal incomeBalance;

    private BigDecimal variance;

    private Date tranDate;

    private Date createdAt;

}
