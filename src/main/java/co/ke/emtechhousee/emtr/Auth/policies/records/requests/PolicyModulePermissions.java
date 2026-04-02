package co.ke.emtechhousee.emtr.Auth.policies.records.requests;

import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;

import java.util.Set;

public record PolicyModulePermissions (
        PoliciesConfig policiesConfig,
        Set<Long> moduleTypesIds,
        Set<Long> permissionIds
){
}
