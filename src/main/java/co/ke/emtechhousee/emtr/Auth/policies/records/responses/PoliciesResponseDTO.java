package co.ke.emtechhousee.emtr.Auth.policies.records.responses;

import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PolicyConfiGRequestDTO;

import java.util.List;

public record PoliciesResponseDTO(
        PolicyConfiGRequestDTO policyDetails,
        List<PermissionsResponseDTO> permissions,
        List<ModuleRes> modules

) {
    public static PoliciesResponseDTO toResponseDTO(PolicyConfiGRequestDTO policyDetails,
                                                    List<PermissionsResponseDTO> permissions, List<ModuleRes> modules) {
        return new PoliciesResponseDTO(
                policyDetails,
                permissions,
                modules);

    }
}
