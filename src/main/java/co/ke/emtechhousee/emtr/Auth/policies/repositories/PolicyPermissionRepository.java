package co.ke.emtechhousee.emtr.Auth.policies.repositories;

import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyPermission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.security.Permission;
import java.util.List;

public interface PolicyPermissionRepository extends JpaRepository<PolicyPermission, Long> {
    List<PolicyPermission> findAllByPoliciesConfig_IdIn(List<Long> policyIds);

    List<PolicyPermission> findByPoliciesConfig_Id(Long policiesConfigId);
}

