package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import java.math.BigDecimal;

public record UnmatchedTotals(
        BigDecimal sourceCredits,
        BigDecimal sourceDebits,
        BigDecimal destCredits,
        BigDecimal destDebits
) {}
