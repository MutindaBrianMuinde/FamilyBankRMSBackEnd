package co.ke.emtechhousee.emtr.Auth.Role.entitiescount.responses;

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

}
