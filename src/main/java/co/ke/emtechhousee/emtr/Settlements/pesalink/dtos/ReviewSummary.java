package co.ke.emtechhousee.emtr.Settlements.pesalink.dtos;

import java.math.BigDecimal;
public record ReviewSummary(
        BigDecimal totalCreditAmount,
        long       totalCreditCount,
        BigDecimal totalDebitAmount,
        long       totalDebitCount,
        BigDecimal totalChargeAmount,
        long       totalChargeCount,
        boolean    vatApplicable,
        BigDecimal vatAmount,
        BigDecimal netSettlement
) {}