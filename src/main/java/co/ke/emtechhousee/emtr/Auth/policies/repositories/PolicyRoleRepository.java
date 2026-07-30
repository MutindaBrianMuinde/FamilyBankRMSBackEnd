package co.ke.emtechhousee.emtr.Auth.policies.repositories;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Set;

public interface PolicyRoleRepository extends JpaRepository<PolicyRole, Long> {

    List<PolicyRole> findAllByRoleConfig(RoleConfig roleConfig);

    List<PolicyRole> findAllByRoleConfig_Id(Long roleConfigId);

    List<PolicyRole> findByPoliciesConfig_IdIn(Set<Long> policyIds);

    void deleteAllByRoleConfig(RoleConfig roleConfig);

    List<PolicyRole> findAllByRoleConfigIn(List<RoleConfig> attr0);

    List<PolicyRole> findAllByPoliciesConfig_id(Long policyId);
}
