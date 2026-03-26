package co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.dtos;

import java.math.BigDecimal;

public record ReviewSummary(
        BigDecimal totalCredits,
        BigDecimal totalDebits,
        BigDecimal netSettlement,
        long totalCreditCount,
        long totalDebitCount
) {}
