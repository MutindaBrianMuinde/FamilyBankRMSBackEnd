package co.ke.emtechhousee.emtr.Settlements.kra;


import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

@Builder
public record KraBalances (
        BigDecimal fblBalance,

         BigDecimal customsBalance,

         BigDecimal incomeBalance,

         BigDecimal variance,

         Date tranDate,

         Date createdAt){




}
