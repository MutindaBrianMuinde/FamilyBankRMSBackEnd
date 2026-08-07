package co.ke.emtechhousee.emtr.Auth.policies.repositories;

import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyModule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Set;

public interface PolicyModuleRepository extends JpaRepository<PolicyModule, Long> {

    List<PolicyModule> findAllByPoliciesConfig_IdIn( List<Long> policyIds);
    List<PolicyModule> findAllByPoliciesConfig_Id(Long policyConfigId);

    List<PolicyModule> findAllByModuleType_Id(Long moduleId);

    void deleteByPoliciesConfig_Id(Long policyId);

    void deleteByPoliciesConfig_IdAndModuleType_IdIn(Long policyId, Set<Long> ids);
}
