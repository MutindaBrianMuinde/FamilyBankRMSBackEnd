package co.ke.emtechhousee.emtr.Auth.policies;

import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PermissionRequestDto;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PoliciesRequestDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PermissionsResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PoliciesResponseDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Map;

public interface PoliciesService {
    void createPolicy(PoliciesRequestDTO policiesRequestDTO);

    void createPermissions(List<PermissionRequestDto> permisionRequestDto);

    Page<PoliciesResponseDTO> getPolicies(String policyName, Long moduleId, Long permissionId, String permissionCategory,             Long roleId,
                                          Pageable  pageable);

    Page<PermissionsResponseDTO> searchPermissions(String permissionName, String permissionCategory,Pageable pageable);

    PoliciesResponseDTO getPolicyById(Long policyId);

    PermissionsResponseDTO getPermissionsById(Long permissionId);

    void updatePolicies(PoliciesRequestDTO policiesRequestDTO);

    void updatePermissions(PermissionRequestDto permissionRequestDto);
    void deletePolicies(Long policyId);
    List<Permissions> getPermissionsByPolicyId(Long  policyId);

    List<Permissions> getPermissionsByPoliciesIds(List<Long>  policiesIds);

    Map<String, List<String>> getModulePermissionsMap(List<Long> policyIds, List<Permissions> permissions);

    List<PoliciesResponseDTO> getRoleDetailsByRoleId(Long roleId);
}
