package co.ke.emtechhousee.emtr.Auth.Role.entitiescount.responses;

import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.CountEntity;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.enums.CountEntityType;

import java.time.LocalDate;

public record CountResponse(
        CountEntityType countEntityType,

        Long totalCount,
        Long activeCount,

        Long inactiveCount,

        Long deletedCount,

        LocalDate dateOfCount,


        Long approvedCount,

        Long rejectedCount,

        Long pendingUpdateCount,

        Long pendingOnboardingCount
) {
    public static CountResponse fromEntity(CountEntity entity) {
        return new CountResponse(
                entity.getCountEntityType(),
                entity.getTotalCount(),
                entity.getActiveCount(),
                entity.getInactiveCount(),
                entity.getDeletedCount(),
                entity.getDateOfCount(),
                entity.getApprovedCount(),
                entity.getRejectedCount(),
                entity.getPendingUpdateCount(),
                entity.getPendingOnboardingCount()
        );
    }}
