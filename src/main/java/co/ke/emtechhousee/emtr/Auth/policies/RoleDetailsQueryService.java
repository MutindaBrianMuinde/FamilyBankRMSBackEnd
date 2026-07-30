package co.ke.emtechhousee.emtr.Auth.policies;

import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyModule;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyPermission;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyRole;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PolicyConfiGRequestDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.ModuleRes;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PermissionsResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PoliciesResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyRoleRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyModuleRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyPermissionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RoleDetailsQueryService {

    private final PolicyRoleRepository policyRoleRepository;
    private final PolicyModuleRepository policyModuleRepository;
    private final PolicyPermissionRepository policyPermissionRepository;

    public List<PoliciesResponseDTO> getRoleDetailsByRoleId(Long roleId) {
        var policyRole = policyRoleRepository.findAllByRoleConfig_Id(roleId);
        List<PoliciesConfig> policies = policyRole.stream().map(PolicyRole::getPoliciesConfig).toList();

        List<Long> policyIds = policies.stream()
                .map(PoliciesConfig::getId)
                .toList();

        List<PolicyModule> policyModules =
                policyModuleRepository.findAllByPoliciesConfig_IdIn(policyIds);

        List<PolicyPermission> policyPermissions =
                policyPermissionRepository.findAllByPoliciesConfig_IdIn(policyIds);

        Map<Long, List<ModuleRes>> modulesByPolicy =
                policyModules.stream()
                        .collect(Collectors.groupingBy(
                                pm -> pm.getPoliciesConfig().getId(),
                                Collectors.mapping(
                                        pm -> ModuleRes.toMuleRes(pm.getModuleType()),
                                        Collectors.toList()
                                )
                        ));

        Map<Long, List<PermissionsResponseDTO>> permissionsByPolicy =
                policyPermissions.stream()
                        .collect(Collectors.groupingBy(
                                pp -> pp.getPoliciesConfig().getId(),
                                Collectors.mapping(
                                        pp -> PermissionsResponseDTO
                                                .toPermissionsResponseDTO(pp.getPermission()),
                                        Collectors.toList()
                                )
                        ));

        List<PoliciesResponseDTO> listResp = policies.stream()
                .map(policy -> {

                    var policyDto =
                            PolicyConfiGRequestDTO.fromEntityToResponse(policy);

                    return PoliciesResponseDTO.toResponseDTO(
                            policyDto,
                            permissionsByPolicy.getOrDefault(policy.getId(), List.of()),
                            modulesByPolicy.getOrDefault(policy.getId(), List.of())
                    );
                })
                .toList();
        return listResp;
    }
}