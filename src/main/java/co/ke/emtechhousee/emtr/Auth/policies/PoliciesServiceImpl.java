package co.ke.emtechhousee.emtr.Auth.policies;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigHandler;
import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesRoles;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyModule;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyPermission;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyRole;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PermissionRequestDto;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PoliciesRequestDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PolicyConfiGRequestDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.ModuleRes;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PermissionsResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PoliciesResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PoliciesRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyModuleRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyPermissionRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyRoleRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services.ModuleConfigService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PoliciesServiceImpl implements PoliciesService {
    private final PoliciesRolesRepository policiesRolesRepository;
    private final PermissionsRepository permissionsRepository;
    private final ModuleConfigService moduleConfigService;
    private final RoleConfigHandler roleConfigService;
    private final PoliciesRepository policiesRepository;

    private final PolicyModuleRepository policyModuleRepository;
    private final PolicyPermissionRepository policyPermissionRepository;
    private final PolicyRoleRepository policyRoleRepository;


//    @Override
//    public void createPolicy(PoliciesRequestDTO policiesRequestDTO) {
//
//        var roleConfig = new RoleConfig();
//
//        var permissions = findPermissionAllByIds(policiesRequestDTO.permissionId());
//       List<ModuleType> moduleType=null;
//        if(policiesRequestDTO.moduleId() != null) {
//           moduleType= moduleConfigService.findAllByIds(policiesRequestDTO.moduleId());
//        }
//
//        var rbaConfig = new RBAConfig();
//        var policy = PolicyConfiGRequestDTO.fromPoliciesReqToEntity(policiesRequestDTO.policyConfiGRequestDTO());
//        PoliciesRoles policiesRoles = PoliciesRequestDTO.fromRequestToPoliciesRoles(roleConfig, permissions, moduleType,
//                rbaConfig,policy);
//        policiesRolesRepository.save(policiesRoles);
//    }


    @Override
    public void createPolicy(PoliciesRequestDTO dto) {

        var policy = PolicyConfiGRequestDTO
                .fromPoliciesReqToEntity(dto.policyDetails());

        policy = policiesRepository.save(policy);

        List<Permissions> permissions = findPermissionAllByIds(dto.permissionIds());


        List<ModuleType> modules =
                moduleConfigService.findAllByIds(dto.moduleIds());

        RoleConfig roleConfig = null;
        List<PolicyRole> policyRoleList = new ArrayList<>();
        List<PolicyModule> policyModuleList = new ArrayList<>();
        List<PolicyPermission> policyPermissionList = new ArrayList<>();


        for (ModuleType moduleType : modules) {
            var policyModule = PolicyModule.builder()
                    .policiesConfig(policy)
                    .moduleType(moduleType).build();
            policyModuleList.add(policyModule);
        }
        for (Permissions permission : permissions) {
            PolicyPermission policyPermission = PolicyPermission.builder()
                    .policiesConfig(policy)
                    .permission(permission)
                    .build();
            policyPermissionList.add(policyPermission);
        }
        policyModuleRepository.saveAll(policyModuleList);
        policyPermissionRepository.saveAll(policyPermissionList);

//
//        List<PoliciesRoles> relations = new ArrayList<>();
//
//        for (Permissions permission : permissions) {
//            for (ModuleType module : modules) {
//
//                PoliciesRoles relation = PoliciesRoles.builder()
//                        .policy(policy)
//                        .permissions(permission)
//                        .moduleType(module)
//                        .role(roleConfig)
//                        .build();
//
//                relations.add(relation);
//            }
//        }
//
//        policiesRolesRepository.saveAll(relations);
    }

    @Override
    public void createPermissions(PermissionRequestDto permisionRequestDto) {
        var permissions = PermissionRequestDto.fromRequestToEntity(permisionRequestDto);
        permissionsRepository.save(permissions);
    }

    @Override
    public Page<PoliciesResponseDTO> getPolicies(String policyName, Long moduleId, Long permissionId, String permissionCategory, Pageable pageable) {

        var policiesConfigs = policiesRepository.searchPolicies(policyName, moduleId, permissionId, pageable);
        var policyIds = policiesConfigs.getContent().stream().map(PoliciesConfig::getId).toList();
        var modules =
                policyModuleRepository.findAllByPoliciesConfig_IdIn(policyIds).stream().map(md -> ModuleRes.toMuleRes(md.getModuleType())).toList();

        var permissions =
                policyPermissionRepository.findAllByPoliciesConfig_IdIn(policyIds).stream().map(p -> PermissionsResponseDTO.toPermissionsResponseDTO(p.getPermission())).toList();
        var policsConfig = policiesConfigs.getContent().stream().map(PolicyConfiGRequestDTO::frpmEntityToResponse).toList();
        var listResp = policsConfig.stream().map(pcg -> PoliciesResponseDTO.toResponseDTO(pcg, permissions, modules)).toList();
        return new PageImpl<>(listResp, pageable, policiesConfigs.getTotalElements());

//        return policiesConfigs.map(PoliciesResponseDTO::toResponseDTO)

//
//        Page<Long> policyIdPage =
//                policiesRolesRepository.searchPolicyIds(
//                        policyName,
//                        moduleId,
//                        permissionId,
//                        permissionCategory,
//                        pageable
//                );
//        var prs = findListOfPoliciesRoles(policyIdPage.getContent());
//        Map<Long, List<PoliciesRoles>> grouped =
//                prs.stream()
//                        .collect(Collectors.groupingBy(pr -> pr.getPolicy().getId()));
//
////        var policiesRoles = policiesRolesRepository.searchPoliciesRoles(policyName, moduleId, permissionId, permissionCategory, pageable);
//        List<PoliciesResponseDTO> responseList = grouped.values()
//                .stream()
//                .map(policyRelations -> {
//
//                    var policy = policyRelations.get(0).getPolicy();
//
//                    List<Permissions> permissions =
//                            policyRelations.stream()
//                                    .map(PoliciesRoles::getPermissions)
//                                    .distinct()
//                                    .toList();
//
//                    List<ModuleType> modules =
//                            policyRelations.stream()
//                                    .map(PoliciesRoles::getModuleType)
//                                    .distinct()
//                                    .toList();
//                    var moduleres = modules.stream().map(ModuleRes::toMuleRes).toList();
//
//                    return new PoliciesResponseDTO(
//                            policy.getId(),
//                            PolicyConfiGRequestDTO.frpmEntityToResponse(policy),
//                            permissions.stream().map(PermissionsResponseDTO::toPermissionsResponseDTO).collect(Collectors.toList()),
//                            moduleres,
//                            policy.getCreatedAt(),
//                            policy.getUpdatedAt(),
//                            policy.getDeletedAt(),
//                            policy.getPoliciesStatus()
//                    );
//                })
//                .toList();
//
//
//        return new PageImpl<>(
//                responseList,
//                pageable,
//                policyIdPage.getTotalElements()
//        );
    }

    @Override
    public Page<PermissionsResponseDTO> searchPermissions(String permissionName, String permissionCategory, Pageable pageable) {
        var perms = permissionsRepository.searchPermissions(permissionName, permissionCategory, pageable);
        return perms.map(PermissionsResponseDTO::toPermissionsResponseDTO);
    }

    @Override
    public PoliciesResponseDTO getPolicyById(Long policyId) {
        var policy = policiesRepository.findById(policyId).orElseThrow(() -> new ResourceNotFoundException("Policy not found"));

        var modules =
                policyModuleRepository.findAllByPoliciesConfig_Id(policyId).stream().map(md -> ModuleRes.toMuleRes(md.getModuleType())).toList();

        var permissions =
                policyPermissionRepository.findByPoliciesConfig_Id(policyId).stream().map(p -> PermissionsResponseDTO.toPermissionsResponseDTO(p.getPermission())).toList();
        var policyRes= PolicyConfiGRequestDTO.frpmEntityToResponse(policy);
        return PoliciesResponseDTO.toResponseDTO(policyRes,permissions,modules);

//        var policsConfig = policiesConfigs.getContent().stream().map(PolicyConfiGRequestDTO::frpmEntityToResponse).toList();
//        var policy = pr.get(0).getPolicy();
//
//        List<Permissions> permissions =
//                pr.stream()
//                        .map(PoliciesRoles::getPermissions)
//                        .distinct()
//                        .toList();
//
//        List<ModuleType> modules =
//                pr.stream()
//                        .map(PoliciesRoles::getModuleType)
//                        .distinct()
//                        .toList();
//        var moduleres = modules.stream().map(ModuleRes::toMuleRes).toList();
//
//        return new PoliciesResponseDTO(
//                policy.getId(),
//                PolicyConfiGRequestDTO.frpmEntityToResponse(policy),
//                permissions.stream().map(PermissionsResponseDTO::toPermissionsResponseDTO).collect(Collectors.toList()),
//                moduleres,
//                policy.getCreatedAt(),
//                policy.getUpdatedAt(),
//                policy.getDeletedAt(),
//                policy.getPoliciesStatus()
//        );
//        return null;

    }

    @Override
    public PermissionsResponseDTO getPermissionsById(Long permissionId) {

        return PermissionsResponseDTO.toPermissionsResponseDTO(findPermissionById(permissionId));
    }

    @Override
    public void updatePolicies(PoliciesResponseDTO policiesRequestDTO) {
//        var policyRoles = policiesRolesRepository.findByPolicyId(policiesRequestDTO.policyDetails().policyId())
////             .orElseThrow(()->new ResourceNotFoundException("Policy not found"))
//                ;
//        var permissions = permissionsRepository.findAllById(policiesRequestDTO.permissions().stream().map(PermissionsResponseDTO::id).toList());
//        var modules = moduleConfigService.findAllByIds(policiesRequestDTO.modules().stream().map(ModuleRes::moduleId).collect(Collectors.toSet()));
//        policyRoles.stream().map(policyRole->{
//            policyRole.setPermissions(permissions);
//
//        })
    }

    @Override
    public void updatePermissions(PermissionsResponseDTO permissionRequestDto) {
    }

    private Permissions findPermissionById(Long permissionId) {
        return permissionsRepository.findById(permissionId).orElseThrow(() -> new
                ResourceNotFoundException("Permission Not Found"));
    }

    private List<Permissions> findPermissionAllByIds(Set<Long> permissionId) {
        return permissionsRepository.findAllById(permissionId);
    }

    private List<PoliciesRoles> findListOfPoliciesRoles(List<Long> policyIds) {
        return policiesRolesRepository.findByPolicyIdIn(policyIds);
    }


}
