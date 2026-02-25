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
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.*;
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

//    @Override
//    public Page<PoliciesResponseDTO> getPolicies(String policyName, Long moduleId, Long permissionId, String permissionCategory, Pageable pageable) {
//
//        var policiesConfigs = policiesRepository.searchPolicies(policyName, moduleId, permissionId, pageable);
//        var policyIds = policiesConfigs.getContent().stream().map(PoliciesConfig::getId).toList();
//        var modules =
//                policyModuleRepository.findAllByPoliciesConfig_IdIn(policyIds).stream().map(md -> ModuleRes.toMuleRes(md.getModuleType())).toList();
//
//        var permissions =
//                policyPermissionRepository.findAllByPoliciesConfig_IdIn(policyIds).stream().map(p -> PermissionsResponseDTO.toPermissionsResponseDTO(p.getPermission())).toList();
//        var policsConfig = policiesConfigs.getContent().stream().map(PolicyConfiGRequestDTO::frpmEntityToResponse).toList();
//        var listResp = policsConfig.stream().map(pcg -> PoliciesResponseDTO.toResponseDTO(pcg, permissions, modules)).toList();
//
//        return new PageImpl<>(listResp, pageable, policiesConfigs.getTotalElements());
//
//    }


    @Override
    public Page<PoliciesResponseDTO> getPolicies(
            String policyName,
            Long moduleId,
            Long permissionId,
            String permissionCategory,
            Pageable pageable) {

        Page<PoliciesConfig> policiesPage =
                policiesRepository.searchPolicies(policyName, moduleId, permissionId, pageable);

        List<PoliciesConfig> policies = policiesPage.getContent();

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
                            PolicyConfiGRequestDTO.frpmEntityToResponse(policy);

                    return PoliciesResponseDTO.toResponseDTO(
                            policyDto,
                            permissionsByPolicy.getOrDefault(policy.getId(), List.of()),
                            modulesByPolicy.getOrDefault(policy.getId(), List.of())
                    );
                })
                .toList();

        return new PageImpl<>(listResp, pageable, policiesPage.getTotalElements());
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
    @Transactional
    public void updatePolicies(PoliciesRequestDTO dto) {

        Long policyId = dto.policyDetails().policyId();

        PoliciesConfig policy = policiesRepository.findById(policyId)
                .orElseThrow(() -> new ResourceNotFoundException("Policy not found"));

        updatePolicyPermissions(policy, dto.permissionIds());
        updatePolicyModules(policy, dto.moduleIds());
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

    private void updatePolicyPermissions(PoliciesConfig policy, Set<Long> incomingPermissionIds) {

        Long policyId = policy.getId();

        Set<Long> existingPermissionIds =
                policyPermissionRepository.findByPoliciesConfig_Id(policyId)
                        .stream()
                        .map(pp -> pp.getPermission().getId())
                        .collect(Collectors.toSet());

        if (existingPermissionIds.equals(incomingPermissionIds)) {
            return;
        }

        if (incomingPermissionIds == null || incomingPermissionIds.isEmpty()) {
            policyPermissionRepository.deleteByPoliciesConfig_Id(policyId);
            return;
        }

        Set<Long> toRemove = new HashSet<>(existingPermissionIds);
        toRemove.removeAll(incomingPermissionIds);

        Set<Long> toAdd = new HashSet<>(incomingPermissionIds);
        toAdd.removeAll(existingPermissionIds);

        if (!toRemove.isEmpty()) {
            policyPermissionRepository
                    .deleteByPoliciesConfig_IdAndPermission_IdIn(policyId, toRemove);
        }

        if (!toAdd.isEmpty()) {
            List<PolicyPermission> newPermissions = toAdd.stream()
                    .map(permissionId -> {
                        PolicyPermission pp = new PolicyPermission();
                        pp.setPoliciesConfig(policy);

                        Permissions permission = new Permissions();
                        permission.setId(permissionId);
                        pp.setPermission(permission);

                        return pp;
                    })
                    .toList();

            policyPermissionRepository.saveAll(newPermissions);
        }
    }

    private void updatePolicyModules(PoliciesConfig policy, Set<Long> incomingModuleIds) {

        Long policyId = policy.getId();

        Set<Long> existingModuleIds =
                policyModuleRepository.findAllByPoliciesConfig_Id(policyId)
                        .stream()
                        .map(pm -> pm.getModuleType().getId())
                        .collect(Collectors.toSet());

        if (existingModuleIds.equals(incomingModuleIds)) {
            return;
        }

        if (incomingModuleIds == null || incomingModuleIds.isEmpty()) {
            policyModuleRepository.deleteByPoliciesConfig_Id(policyId);
            return;
        }

        Set<Long> toRemove = new HashSet<>(existingModuleIds);
        toRemove.removeAll(incomingModuleIds);

        Set<Long> toAdd = new HashSet<>(incomingModuleIds);
        toAdd.removeAll(existingModuleIds);

        if (!toRemove.isEmpty()) {
            policyModuleRepository
                    .deleteByPoliciesConfig_IdAndModuleType_IdIn(policyId, toRemove);
        }

        if (!toAdd.isEmpty()) {
            List<PolicyModule> newModules = toAdd.stream()
                    .map(moduleId -> {
                        PolicyModule pm = new PolicyModule();
                        pm.setPoliciesConfig(policy);

                        ModuleType module = new ModuleType();
                        module.setId(moduleId);
                        pm.setModuleType(module);

                        return pm;
                    })
                    .toList();

            policyModuleRepository.saveAll(newModules);
        }
    }
}
