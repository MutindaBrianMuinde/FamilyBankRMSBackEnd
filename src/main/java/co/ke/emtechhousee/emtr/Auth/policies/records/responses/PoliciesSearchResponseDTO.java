package co.ke.emtechhousee.emtr.Auth.policies.records.responses;

import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PolicyConfiGRequestDTO;

public record PoliciesSearchResponseDTO (
    PolicyConfiGRequestDTO policyDetails


) {
    public static PoliciesSearchResponseDTO toResponseDTO(PolicyConfiGRequestDTO policyDetails
                                                  ) {
        return new PoliciesSearchResponseDTO(
                policyDetails);
    }

}