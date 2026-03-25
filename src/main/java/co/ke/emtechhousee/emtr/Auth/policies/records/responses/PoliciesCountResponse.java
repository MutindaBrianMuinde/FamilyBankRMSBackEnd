package co.ke.emtechhousee.emtr.Auth.policies.records.responses;

public record PoliciesCountResponse(
         Long activePoliciesCount,

         Long inactivePoliciesCount,

         Long deletedPoliciesCount
) {
}
