package co.ke.emtechhousee.emtr.Auth.policies.records.responses;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;

public record ModuleRes(
        Long moduleId,
        String moduleName
) {
    public static ModuleRes toMuleRes(ModuleType moduleType) {
        return new ModuleRes(moduleType.getId(),
                moduleType.getModuleName());
    }
}
