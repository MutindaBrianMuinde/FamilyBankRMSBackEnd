package co.ke.emtechhousee.emtr.Settlements.kra.records;


import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
//@Entity
@Builder
public class RevenueCollection {


    private String taxObligation;

    private String taxCode;

    private BigDecimal amount;

    private String tranDate;

    private String cbkAccount;
}
