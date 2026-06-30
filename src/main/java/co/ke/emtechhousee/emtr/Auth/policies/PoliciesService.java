package co.ke.emtechhousee.emtr.Auth.policies;

import co.ke.emtechhousee.emtr.Auth.User.Request.ApprovalConfigRequest;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.globaldraft.UpdateRecordsType;
import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PermissionRequestDto;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PoliciesRequestDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PermissionsResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PoliciesCountResponse;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PoliciesResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PoliciesSearchResponseDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO.ModuleTypeResponseDTO;
import jakarta.transaction.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Map;
import java.util.Set;

public interface PoliciesService {
    void createPolicy(PoliciesRequestDTO policiesRequestDTO);

    void createPermissions(List<PermissionRequestDto> permisionRequestDto);

    Page<PoliciesSearchResponseDTO> getPolicies(String policyName, Long moduleId, Long permissionId,
                                                PERMISSION_CATEGORY permissionCategory,
                                                Long roleId, String permissionSubCategory,
                                                PoliciesStatus policiesStatus, ApprovalStatus approvalStatus,
                                                            Pageable  pageable);

    Page<PermissionsResponseDTO> searchPermissions(String permissionName, PERMISSION_CATEGORY permissionCategory,Pageable pageable);

    PoliciesResponseDTO getPolicyById(Long policyId);

    PermissionsResponseDTO getPermissionsById(Long permissionId);

    void updatePolicies(PoliciesRequestDTO policiesRequestDTO);

    void updatePermissions(PermissionRequestDto permissionRequestDto);

    @Transactional
    void approvePolicies(ApprovalConfigRequest approvalConfigRequest);
    @Transactional
    void approvePolicies(ApprovalConfigRequest approvalConfigRequest, UpdateRecordsType updateRecordsType);

    void deletePolicies(Long policyId);

    Set<PoliciesConfig> findByModuleIdAndPermissionName(Long moduleId, String permissionName);

    Set<String> getSetOfEmailsFromPolicIes(Set<PoliciesConfig> policiesConfigs);

    List<Permissions> getPermissionsByPolicyId(Long  policyId);

    List<Permissions> getPermissionsByPoliciesIds(List<Long>  policiesIds);

    Map<String, List<String>> getModulePermissionsMap(List<Long> policyIds, List<Permissions> permissions);

    List<PoliciesResponseDTO> getRoleDetailsByRoleId(Long roleId);

    List<ModuleTypeResponseDTO>  getModulesByPolicyId(Long policyId);

    PoliciesCountResponse getPolicyStatusAnalytics();
}
