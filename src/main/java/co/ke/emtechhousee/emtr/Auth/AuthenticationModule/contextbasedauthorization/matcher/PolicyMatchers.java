package co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.matcher;

import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.annotation.CustomAuthenticationToken;

@Component
@RequiredArgsConstructor
public class PolicyMatchers {

    private final PolicyEnforcer policyEnforcer;

    public PolicyAuthorizationManager configPolicy(String permission) {
        return new PolicyAuthorizationManager(
                permission, PERMISSION_CATEGORY.CONFIG, null, policyEnforcer
        );
    }

    public AuthorizationManager<RequestAuthorizationContext> configPolicyAnyOf(String... permissions) {
        return (authSupplier, context) -> {
            Authentication authentication = authSupplier.get();
            if (!(authentication instanceof CustomAuthenticationToken token) || !authentication.isAuthenticated()) {
                return new AuthorizationDecision(false);
            }

            for (String permission : permissions) {
                try {
                    policyEnforcer.enforceConfig(token, permission);
                    return new AuthorizationDecision(true);
                } catch (AccessDeniedException ignored) {
                    // Try the next accepted permission.
                }
            }
            return new AuthorizationDecision(false);
        };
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
