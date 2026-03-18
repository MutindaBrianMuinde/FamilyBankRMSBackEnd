package co.ke.emtechhousee.emtr.Auth.policies.repositories;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PolicyRoleRepository extends JpaRepository<PolicyRole, Long> {

    List<PolicyRole> findAllByRoleConfig(RoleConfig roleConfig);
    List<PolicyRole> findAllByRoleConfig_Id(Long roleConfigId);


    void deleteAllByRoleConfig(RoleConfig roleConfig);

    List<PolicyRole> findAllByRoleConfigIn(List<RoleConfig> attr0);
}
