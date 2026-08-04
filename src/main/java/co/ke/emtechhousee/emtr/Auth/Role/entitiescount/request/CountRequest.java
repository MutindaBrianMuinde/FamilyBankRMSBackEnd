package co.ke.emtechhousee.emtr.Auth.Role.entitiescount.request;

import java.time.LocalDate;

public record CountRequest(Long totalCount,
                           Long activeCount,

                           Long inactiveCount,

                           Long deletedCount,

                           Long approvedCount,

                           Long rejectedCount,

                           Long pendingUpdateCount,

                           Long pendingOnboardingCount
) {

}
