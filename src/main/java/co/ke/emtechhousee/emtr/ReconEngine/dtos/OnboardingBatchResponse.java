package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.enums.OnboardingStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OnboardingBatchResponse(
        Long id,
        String fileName,
        String moduleTypeName,
        String glMaintenanceName,
        int totalRecords,
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        OnboardingStatus status,
        LocalDateTime startedAt,
        LocalDateTime completedAt,
        String failureReason
) {}