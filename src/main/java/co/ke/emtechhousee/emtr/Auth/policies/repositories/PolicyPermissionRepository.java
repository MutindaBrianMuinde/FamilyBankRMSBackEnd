package co.ke.emtechhousee.emtr.Auth.policies.repositories;

import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyPermission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Set;

public interface PolicyPermissionRepository extends JpaRepository<PolicyPermission, Long> {
    List<PolicyPermission> findAllByPoliciesConfig_IdIn(List<Long> policyIds);

    List<PolicyPermission> findByPoliciesConfig_Id(Long policiesConfigId);

    void deleteByPoliciesConfig_Id(Long policyId);

    void deleteByPoliciesConfig_IdAndPermission_IdIn(Long policyId, Set<Long> ids);

    List<PolicyPermission> findAllByPermissionPermissionName(String permissionPermissionName);
}

