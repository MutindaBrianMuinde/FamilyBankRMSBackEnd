package co.ke.emtechhousee.emtr.Settlements.kra.records;


import lombok.*;
import java.math.BigDecimal;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
//@Entity
@Builder
public class SweepingSummary {

    private String taxCode;

    private String taxMapping;

    private String cbkAccount;

    private String tranDate;

    private BigDecimal amount;


}
