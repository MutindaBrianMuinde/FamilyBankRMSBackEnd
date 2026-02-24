package co.ke.emtechhousee.emtr.Auth.policies.records.requests;

import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.constraints.NotNull;

public record PolicyConfiGRequestDTO(
        @Hidden
        Long policyId,
        @NotNull(message = "Policy name cannot be null")
        String policyName,
        @NotNull(message = "Please provide a policy description")
        String policyDescription,
        @Hidden
        PoliciesStatus policiesStatus
) {
    public static PoliciesConfig fromPoliciesReqToEntity(PolicyConfiGRequestDTO policyConfiGRequestDTO) {
        return PoliciesConfig.builder()
                .policyName(policyConfiGRequestDTO.policyName)
                .policyDescription(policyConfiGRequestDTO.policyDescription)
                .policiesStatus(PoliciesStatus.ACTIVE)
                .build();
    }
    public static PolicyConfiGRequestDTO frpmEntityToResponse(PoliciesConfig policiesConfig) {
        return new PolicyConfiGRequestDTO(policiesConfig.getId(),policiesConfig.getPolicyName(),
                policiesConfig.getPolicyDescription(),policiesConfig.getPoliciesStatus());
    }
}
