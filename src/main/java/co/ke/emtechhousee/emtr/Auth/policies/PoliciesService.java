package co.ke.emtechhousee.emtr.Auth.policies;

import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PermissionRequestDto;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PoliciesRequestDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PermissionsResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PoliciesResponseDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
public interface PoliciesService {
    void createPolicy(PoliciesRequestDTO policiesRequestDTO);

    void createPermissions(PermissionRequestDto permisionRequestDto);

    Page<PoliciesResponseDTO> getPolicies(String policyName, Long moduleId, Long permissionId, String permissionCategory, Pageable  pageable);

    Page<PermissionsResponseDTO> searchPermissions(String permissionName, String permissionCategory,Pageable pageable);

    PoliciesResponseDTO getPolicyById(Long policyId);

    PermissionsResponseDTO getPermissionsById(Long permissionId);

    void updatePolicies(PoliciesResponseDTO policiesRequestDTO);

    void updatePermissions(PermissionsResponseDTO permissionRequestDto);
}
