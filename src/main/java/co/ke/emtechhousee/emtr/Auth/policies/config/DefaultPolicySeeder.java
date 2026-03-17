package co.ke.emtechhousee.emtr.Auth.policies.config;


import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyPermission;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class DefaultPolicySeeder   {

    private final PoliciesRepository policiesRepository;
    private final PermissionsRepository permissionsRepository;
    private final PolicyPermissionRepository policyPermissionRepository;


    public PoliciesConfig run(String... args) {

        String policyName = "ALL_CONFIG_POLICY";

        boolean exists = policiesRepository.existsByPolicyName(policyName);

        if (exists) {
            return policiesRepository.findByPolicyName(policyName).orElse(null);
        }

        // create policy
        PoliciesConfig policy = new PoliciesConfig();
        policy.setPolicyName(policyName);
        policy.setPolicyDescription("Default policy containing all CONFIG permissions");

        policy = policiesRepository.save(policy);

        // fetch all CONFIG permissions
        List<Permissions> configPermissions =
                permissionsRepository.findByPermissionCategory(PERMISSION_CATEGORY.CONFIG);

        // attach permissions
        PoliciesConfig finalPolicy = policy;
        List<PolicyPermission> policyPermissions =
                configPermissions.stream()
                        .map(permission ->
                                PolicyPermission.builder()
                                        .policiesConfig(finalPolicy)
                                        .permission(permission)
                                        .build()
                        )
                        .toList();

       var pol= policyPermissionRepository.saveAll(policyPermissions);

        log.info("Default policy ALL_CONFIG_POLICY created with {} permissions",
                configPermissions.size());
        policiesRepository.save(policy);
        return policiesRepository.findByPolicyName("ALL_CONFIG_POLICY").orElse(null);
    }
}