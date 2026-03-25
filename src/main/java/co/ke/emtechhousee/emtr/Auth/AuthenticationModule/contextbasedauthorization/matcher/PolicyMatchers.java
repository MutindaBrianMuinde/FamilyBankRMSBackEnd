package co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.matcher;

import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PolicyMatchers {

    private final PolicyEnforcer policyEnforcer;

    public PolicyAuthorizationManager configPolicy(String permission) {
        return new PolicyAuthorizationManager(
                permission, PERMISSION_CATEGORY.CONFIG, null, policyEnforcer
        );
    }

    public PolicyAuthorizationManager modulePolicy(String permission) {
        return new PolicyAuthorizationManager(
                permission, PERMISSION_CATEGORY.MODULE, "moduleTypeId", policyEnforcer
        );
    }
    public PolicyAuthorizationManager modulePolicy(String permission, String moduleField) {
        return new PolicyAuthorizationManager(
                permission, PERMISSION_CATEGORY.MODULE, moduleField, policyEnforcer
        );
    }
}