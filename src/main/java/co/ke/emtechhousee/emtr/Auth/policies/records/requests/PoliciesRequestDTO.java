package co.ke.emtechhousee.emtr.Auth.policies.records.requests;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesRoles;
import co.ke.emtechhousee.emtr.Auth.policies.entities.RBAConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.Set;

public record PoliciesRequestDTO(

        @Valid
        PolicyConfiGRequestDTO policyDetails,

        @NotNull(message = "permission Id cannot be null")
        @NotEmpty(message = "One or more permissions is required")
        Set<Long> permissionIds,

        @NotNull(message = "Module Id cannot be null")
        Set<Long> moduleIds
) {
    public static PoliciesRoles fromRequestToPoliciesRoles(RoleConfig roleConfig,
                                                           Permissions permissions, ModuleType moduleType, RBAConfig rbaConfig, PoliciesConfig policiesConfig) {

        return PoliciesRoles.builder()
                .policy(policiesConfig)
                .role(roleConfig)
                .permissions(permissions)
                .moduleType(moduleType)
//                .rbacConfig(rbaConfig)
                .build();
    }
}
