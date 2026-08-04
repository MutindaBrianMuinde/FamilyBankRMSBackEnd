package co.ke.emtechhousee.emtr.Settlements.kra.records;

import lombok.Builder;

import java.math.BigDecimal;

@Builder
public record PrnBreakDown(
        String prn,
        String taxCode,
        BigDecimal amount
) {
}
