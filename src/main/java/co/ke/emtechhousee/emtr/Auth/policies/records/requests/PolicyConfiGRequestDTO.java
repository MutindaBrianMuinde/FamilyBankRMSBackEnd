package co.ke.emtechhousee.emtr.Auth.policies.records.requests;

import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record PolicyConfiGRequestDTO(
        Long id,
        @NotNull(message = "Policy name cannot be null")
        @NotEmpty(message = "Policy name cannot be Empty")

        String policyName,
        @NotNull(message = "Please provide a configPolicy description")
        @NotEmpty(message = "Please provide a configPolicy description")
        String policyDescription,
        PoliciesStatus policyStatus,
        ApprovalStatus approvalStatus
) {
    public static PoliciesConfig fromPoliciesReqToEntity(PolicyConfiGRequestDTO policyConfiGRequestDTO) {
        return PoliciesConfig.builder()
                .policyName(policyConfiGRequestDTO.policyName.toUpperCase())
                .policyDescription(policyConfiGRequestDTO.policyDescription)
                .build();
    }
    public static PolicyConfiGRequestDTO fromEntityToResponse(PoliciesConfig policiesConfig) {
        return new PolicyConfiGRequestDTO(policiesConfig.getId(),policiesConfig.getPolicyName(),
                policiesConfig.getPolicyDescription(),policiesConfig.getPoliciesStatus(),policiesConfig.getApprovalStatus());
    }
}
