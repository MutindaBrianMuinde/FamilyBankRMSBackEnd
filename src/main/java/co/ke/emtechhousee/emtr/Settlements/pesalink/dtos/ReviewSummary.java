package co.ke.emtechhousee.emtr.Settlements.pesalink.dtos;

import java.math.BigDecimal;

public record ReviewSummary(
        BigDecimal totalCredits,
        BigDecimal totalDebits,
        BigDecimal netSettlement,
        long totalCreditCount,
        long totalDebitCount
) {}
