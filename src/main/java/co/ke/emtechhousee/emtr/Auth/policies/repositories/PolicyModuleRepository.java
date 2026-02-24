package co.ke.emtechhousee.emtr.Auth.policies.repositories;

import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyModule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PolicyModuleRepository extends JpaRepository<PolicyModule, Long> {

    List<PolicyModule> findAllByPoliciesConfig_IdIn( List<Long> policyIds);
    List<PolicyModule> findAllByPoliciesConfig_Id(Long policyConfigId);
}
