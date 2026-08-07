package co.ke.emtechhousee.emtr.Auth.policies;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import co.ke.emtechhousee.emtr.Audit.service.AuditEventService;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.CountService;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.enums.CountEntityType;
import co.ke.emtechhousee.emtr.Auth.User.Request.ApprovalConfigRequest;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyModule;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyPermission;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyRole;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PermissionRequestDto;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PoliciesRequestDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PolicyConfiGRequestDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PolicyModulePermissions;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.*;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.*;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO.ModuleTypeResponseDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services.ModuleConfigService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.globaldraft.DraftsService;
import co.ke.emtechhousee.emtr.globaldraft.UpdateRecordsType;
import co.ke.emtechhousee.emtr.notificationengine.NotificationService;
import co.ke.emtechhousee.emtr.notificationengine.enums.ActionTypes;
import co.ke.emtechhousee.emtr.notificationengine.enums.EntityType;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationChannel;
import co.ke.emtechhousee.emtr.notificationengine.requests.CheckerRequest;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PoliciesServiceImpl implements PoliciesService {
    private final PermissionsRepository permissionsRepository;
    private final ModuleConfigService moduleConfigService;
    private final PoliciesRepository policiesRepository;
    private final PolicyModuleRepository policyModuleRepository;
    private final PolicyPermissionRepository policyPermissionRepository;
    private final PolicyRoleRepository policyRoleRepository;
    private final UserRepository userRepository;
    private final DraftsService draftsService;
    private final CountService countService;
    private final NotificationService notificationService;
    private final RoleDetailsQueryService roleDetailsQueryService;
    private final AuditEventService auditEvent;


    @Override
    @Transactional
    public void createPolicy(PoliciesRequestDTO dto) {

        var policy = PolicyConfiGRequestDTO
                .fromPoliciesReqToEntity(dto.policyDetails());

        policy.setNumberOfPermissions(dto.permissionIds().size());
        policy.setApprovalStatus(ApprovalStatus.PENDING_ONBOARDING_APPROVAL);
//        if (policy.getNumberOfPermissions() < 1) {
//            policy.setPoliciesStatus(PoliciesStatus.INACTIVE);
//        }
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
        countService.calculateCounts(policiesRepository.getPolicyCounts(), CountEntityType.POLICIES);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "POLICY_CREATED",
                String.format("Policy '%s' created and submitted for approval", policy.getPolicyName()),
                "Policy", "policy_" + policy.getId(), policy.getPolicyName(), Map.of(
                        "policyId", policy.getId(),
                        "policyName", policy.getPolicyName(),
                        "description", policy.getPolicyDescription() != null ? policy.getPolicyDescription() : "",
                        "permissionCount", dto.permissionIds().size(),
                        "moduleCount", dto.moduleIds().size(),
                        "approvalStatus", policy.getApprovalStatus().name()
                ));

        CheckerRequest req = new CheckerRequest();
        req.setChannel(NotificationChannel.BOTH);
        req.setPermissionName("APPROVE_POLICY");

        req.setEntityId(policy.getId().toString());
        req.setEntityType(EntityType.POLICY);
        req.setInitiatedBy(policy.getMaker());

        req.setMakerName(policy.getMaker());
        req.setActionType(ActionTypes.APPROVE_POLICY.toString());
        req.setEntityName(policy.getPolicyName());
        req.setDescription("Policy Onboarding approval for " + policy.getPolicyName());
        req.setSubmittedAt(LocalDateTime.now().toString());
        req.setAppLink("/admin/access-policies/view/" + policy.getId());
        notificationService.notifyChecker(req);

    }

    @Override
    public void createPermissions(List<PermissionRequestDto> permisionRequestDtos) {
        var permissions =
                permisionRequestDtos.stream().map(PermissionRequestDto::fromRequestToEntity).toList();
        permissionsRepository.saveAll(permissions);
    }

    @Override
    public Page<PoliciesSearchResponseDTO> getPolicies(
            String policyName,
            Long moduleId,
            Long permissionId,
            PERMISSION_CATEGORY permissionCategory,
            Long roleId, String permissionSubcategory,
            PoliciesStatus policiesStatus,
            ApprovalStatus approvalStatus,
            Pageable pageable) {

        Page<PoliciesConfig> policiesPage =
                policiesRepository.searchPolicies(policyName, moduleId, permissionId, roleId, permissionCategory, permissionSubcategory, policiesStatus, approvalStatus, pageable);

        List<PoliciesConfig> policies = policiesPage.getContent();

        List<Long> policyIds = policies.stream()
                .map(PoliciesConfig::getId)
                .toList();

        List<PoliciesSearchResponseDTO> listResp = policies.stream()
                .map(policy -> {

                    var policyDto =
                            PolicyConfiGRequestDTO.fromEntityToResponse(policy);

                    return PoliciesSearchResponseDTO.toResponseDTO(
                            policyDto
                    );
                })
                .toList();

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "POLICY_VIEWED",
                String.format("Policies list viewed: %d records", policiesPage.getTotalElements()),
                "Policy", null, null, null);

        return new PageImpl<>(listResp, pageable, policiesPage.getTotalElements());
    }

    @Override
    public Page<PermissionsResponseDTO> searchPermissions(String permissionName, PERMISSION_CATEGORY permissionCategory, Pageable pageable) {
        var perms = permissionsRepository.findAll(
                PermissionSpecificationQueries.search(permissionName, permissionCategory),
                pageable
        );

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "PERMISSION_VIEWED",
                String.format("Permissions list viewed: %d records", perms.getTotalElements()),
                "Permission", null, null, null);

        return perms.map(PermissionsResponseDTO::toPermissionsResponseDTO);
    }


    @Override
    public PoliciesResponseDTO getPolicyById(Long policyId) {
        var policy = policiesRepository.findById(policyId).orElseThrow(() -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "POLICY_VIEWED",
                    String.format("Policy view failed: policy with id %s not found", policyId),
                    "Policy", "policy_" + policyId, null, null);
            return new ResourceNotFoundException("Policy not found");
        });

        var modules =
                policyModuleRepository.findAllByPoliciesConfig_Id(policyId).stream().map(md -> ModuleRes.toMuleRes(md.getModuleType())).toList();

        var permissions =
                policyPermissionRepository.findByPoliciesConfig_Id(policyId).stream().map(p -> PermissionsResponseDTO.toPermissionsResponseDTO(p.getPermission())).toList();
        var policyRes = PolicyConfiGRequestDTO.fromEntityToResponse(policy);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "POLICY_VIEWED",
                String.format("Policy '%s' viewed", policy.getPolicyName()),
                "Policy", "policy_" + policyId, policy.getPolicyName(), null);

        return PoliciesResponseDTO.toResponseDTO(policyRes, permissions, modules);

    }

    @Override
    public PermissionsResponseDTO getPermissionsById(Long permissionId) {
        var permission = findPermissionById(permissionId);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "PERMISSION_VIEWED",
                String.format("Permission '%s' viewed", permission.getPermissionName()),
                "Permission", "permission_" + permissionId, permission.getPermissionName(), null);

        return PermissionsResponseDTO.toPermissionsResponseDTO(permission);
    }

    @Override
    @Transactional
    public void updatePolicies(PoliciesRequestDTO dto) {

        Long policyId = dto.policyDetails().id();

        PoliciesConfig policy = policiesRepository.findById(policyId)
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "POLICY_MODIFIED",
                            String.format("Policy update failed: policy with id %s not found", policyId),
                            "Policy", "policy_" + policyId, null, null);
                    return new ResourceNotFoundException("Policy not found");
                });

        // Capture BEFORE state
        PoliciesConfig before = new PoliciesConfig();
        before.setId(policy.getId());
        before.setPolicyName(policy.getPolicyName());
        before.setPolicyDescription(policy.getPolicyDescription());
        before.setApprovalStatus(policy.getApprovalStatus());

        // Apply changes
        policy.setPolicyName(dto.policyDetails().policyName());
        policy.setPolicyDescription(dto.policyDetails().policyDescription());
        policy.setApprovalStatus(ApprovalStatus.PENDING_UPDATE_APPROVAL);
//        updatePolicyPermissions(policy, dto.permissionIds());
//        updatePolicyModules(policy, dto.moduleIds());


//        policy.setNumberOfPermissions(dto.permissionIds().size());
//        if (policy.getNumberOfPermissions() < 1) {
//        }
//        policy.setPoliciesStatus(PoliciesStatus.INACTIVE);
        var draft = draftsService.createDraft(dto.policyDetails().id(), UpdateRecordsType.POLICY, new PolicyModulePermissions(
                policy, dto.moduleIds(), dto.permissionIds()
        ));
//        policiesRepository.save(policy);
        countService.calculateCounts(policiesRepository.getPolicyCounts(), CountEntityType.POLICIES);

        // Capture AFTER state
        PoliciesConfig after = new PoliciesConfig();
        after.setId(policy.getId());
        after.setPolicyName(dto.policyDetails().policyName());
        after.setPolicyDescription(dto.policyDetails().policyDescription());
        after.setApprovalStatus(ApprovalStatus.PENDING_UPDATE_APPROVAL);

        // Meta is for workflow context only
        Map<String, Object> meta = new HashMap<>();
        meta.put("draftId", draft.getId());
        meta.put("approvalAction", "UPDATE_SUBMITTED");
        meta.put("requiresApproval", true);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "POLICY_MODIFIED",
                String.format("Policy '%s' updated and submitted for approval", policy.getPolicyName()),
                "Policy", "policy_" + policy.getId(), policy.getPolicyName(),
                before, after, meta);

        CheckerRequest req = new CheckerRequest();
        req.setChannel(NotificationChannel.BOTH);
        req.setPermissionName("APPROVE_POLICY");

        req.setEntityId(policy.getId().toString());
        req.setEntityType(EntityType.POLICY);
        req.setInitiatedBy(policy.getMaker());

        req.setMakerName(draft.getMaker());
        req.setActionType(ActionTypes.APPROVE_POLICY.toString());
        req.setEntityName(policy.getPolicyName());
        req.setDescription("Policy update approval for " + policy.getPolicyName());
        req.setSubmittedAt(LocalDateTime.now().toString());
        req.setAppLink("/admin/access-policies/view/" + policy.getId());
        notificationService.notifyChecker(req);
    }

    @Transactional
    @Override
    public void approvePolicies(ApprovalConfigRequest approvalConfigRequest) {
        draftsService.approveRecordsUpdated(approvalConfigRequest,
                UpdateRecordsType.POLICY);
        countService.calculateCounts(policiesRepository.getPolicyCounts(), CountEntityType.POLICIES);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "POLICY_APPROVED",
                String.format("Policy approval processed with status: %s", approvalConfigRequest.approvalStatus()),
                "Policy", "policy_" + approvalConfigRequest.entityId(), null, Map.of(
                        "entityId", approvalConfigRequest.entityId(),
                        "approvalStatus", approvalConfigRequest.approvalStatus().name(),
                        "updateRecordsType", UpdateRecordsType.POLICY.name()
                ));
    }

    @Transactional
    @Override
    public void approvePolicies(ApprovalConfigRequest approvalConfigRequest, UpdateRecordsType updateRecordsType) {
        draftsService.approveRecordsUpdated(approvalConfigRequest,
                approvalConfigRequest.updateRecordsType());
        countService.calculateCounts(policiesRepository.getPolicyCounts(), CountEntityType.POLICIES);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "POLICY_APPROVED",
                String.format("Policy approval processed with status: %s", approvalConfigRequest.approvalStatus()),
                "Policy", "policy_" + approvalConfigRequest.entityId(), null, Map.of(
                        "entityId", approvalConfigRequest.entityId(),
                        "approvalStatus", approvalConfigRequest.approvalStatus().name(),
                        "updateRecordsType", approvalConfigRequest.updateRecordsType().name()
                ));
    }

    @Transactional
    public void deletePolicies(Long policyId) {
        var policy = policiesRepository.findById(policyId).orElse(null);

        // Capture full state before deletion for rollback capability
        Map<String, Object> deletedState = null;
        String policyName = null;
        if (policy != null) {
            policyName = policy.getPolicyName();
            deletedState = new HashMap<>();
            deletedState.put("policyId", policy.getId());
            deletedState.put("policyName", policy.getPolicyName());
            deletedState.put("policyDescription", policy.getPolicyDescription() != null ? policy.getPolicyDescription() : "");
            deletedState.put("numberOfPermissions", policy.getNumberOfPermissions());
            deletedState.put("policiesStatus", policy.getPoliciesStatus() != null ? policy.getPoliciesStatus().name() : "");
            deletedState.put("approvalStatus", policy.getApprovalStatus() != null ? policy.getApprovalStatus().name() : "");
        }

        policyPermissionRepository.deleteByPoliciesConfig_Id(policyId);
        policyModuleRepository.deleteByPoliciesConfig_Id(policyId);
        policiesRepository.deleteById(policyId);
//        var policy = policiesRepository.findById(policyId).orElseThrow(() -> new ResourceNotFoundException("Policy not found"));
//        policy.setPoliciesStatus(PoliciesStatus.DELETED);
//        policiesRepository.save(policy);
        countService.calculateCounts(policiesRepository.getPolicyCounts(), CountEntityType.POLICIES);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "POLICY_DELETED",
                String.format("Policy '%s' deleted", policyName != null ? policyName : policyId),
                "Policy", "policy_" + policyId, policyName, deletedState);

    }

    @Override
    public Set<PoliciesConfig> findByModuleIdAndPermissionName(Long moduleId, String permissionName) {

        if (moduleId != null) {
            List<PolicyModule> policyModules = policyModuleRepository.findAllByModuleType_Id(moduleId);

            Set<PoliciesConfig> policiesConfigs = policyModules.stream().map(PolicyModule::getPoliciesConfig).collect(Collectors.toSet());
            return policyPermissionRepository.findAllByPoliciesConfig_IdIn(policiesConfigs.stream().map(PoliciesConfig::
                            getId).toList())
                    .stream()
                    .filter(pm -> pm.getPermission().getPermissionName().equals(permissionName))
                    .map(PolicyPermission::getPoliciesConfig).collect(Collectors.toSet());
        } else {
            return policyPermissionRepository.findAllByPermissionPermissionName(permissionName).stream().map(PolicyPermission::
                    getPoliciesConfig).collect(Collectors.toSet());

        }

    }

    @Override
    public Set<String> getSetOfEmailsFromPolicIes(Set<PoliciesConfig> policiesConfigs) {
        log.warn("getSetOfEmailsFromPolicies policies config " + policiesConfigs);
        List<PolicyRole> policyRoleList = policyRoleRepository.findByPoliciesConfig_IdIn(policiesConfigs.stream()
                .map(PoliciesConfig::getId).collect(Collectors.toSet()));
        log.warn("getSetOfEmailsFromPolicies policies role list   " + policyRoleList);
        var roles = policyRoleList.stream().map(PolicyRole::getRoleConfig).collect(Collectors.toSet());
        log.warn("getSetOfEmailsFromPolicies policies roles " + roles);
        List<User> users = userRepository.findByRoleConfigIn(roles);
        log.warn("Found {}", users.size());
        if (!users.isEmpty()) {

            var userSetEmail = users.stream().map(User::getEmail).collect(Collectors.toSet());
            log.warn("getSetOfEmailsFromPolicies policies user set " + userSetEmail);
            return userSetEmail;
        } else {
            return null;
        }
    }


    @Override
    public void updatePermissions(PermissionRequestDto permissionRequestDto) {
        var permission = permissionsRepository.findById(permissionRequestDto.id())
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "PERMISSION_MODIFIED",
                            String.format("Permission update failed: permission with id %s not found", permissionRequestDto.id()),
                            "Permission", "permission_" + permissionRequestDto.id(), null, null);
                    return new ResourceNotFoundException("Permission not found");
                });

        // Capture BEFORE state
        Permissions before = new Permissions();
        before.setId(permission.getId());
        before.setPermissionName(permission.getPermissionName());
        before.setPermissionCategory(permission.getPermissionCategory());

//        permission.setUpdatedAt(LocalDateTime.now());
        permission.setPermissionCategory(permissionRequestDto.permissionCategory());
        permission.setPermissionName(permissionRequestDto.permissionName());
        permissionsRepository.save(permission);

        // Capture AFTER state
        Permissions after = new Permissions();
        after.setId(permission.getId());
        after.setPermissionName(permission.getPermissionName());
        after.setPermissionCategory(permission.getPermissionCategory());

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "PERMISSION_MODIFIED",
                String.format("Permission '%s' updated", permission.getPermissionName()),
                "Permission", "permission_" + permission.getId(), permission.getPermissionName(),
                before, after, null);
    }


    private Permissions findPermissionById(Long permissionId) {
        return permissionsRepository.findById(permissionId).orElseThrow(() -> new
                ResourceNotFoundException("Permission Not Found"));
    }

    private List<Permissions> findPermissionAllByIds(Set<Long> permissionId) {
        return permissionsRepository.findAllById(permissionId);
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

    @Override
    public List<Permissions> getPermissionsByPolicyId(Long policyId) {
        return policyPermissionRepository.findByPoliciesConfig_Id(policyId).stream().map(PolicyPermission::getPermission).collect(Collectors.toList());
    }

    @Override
    public List<Permissions> getPermissionsByPoliciesIds(List<Long> policiesIds) {
        return policyPermissionRepository.findAllByPoliciesConfig_IdIn(policiesIds).stream().map(PolicyPermission::getPermission).collect(Collectors.toList());
    }

    @Override
    public Map<String, List<String>> getModulePermissionsMap(List<Long> policyIds, List<Permissions> permissions) {
        // permissions already loaded - reuse them
        // one query for modules
        List<PolicyModule> policyModules = policyModuleRepository.findAllByPoliciesConfig_IdIn(policyIds);

        // group permissions by policyId for quick lookup
        Map<Long, List<String>> permsByPolicy = policyPermissionRepository
                .findAllByPoliciesConfig_IdIn(policyIds)
                .stream()
                .collect(Collectors.groupingBy(
                        pp -> pp.getPoliciesConfig().getId(),
                        Collectors.mapping(pp -> pp.getPermission().getPermissionName(), Collectors.toList())
                ));

        // build module -> permissions map in memory
        Map<String, List<String>> result = new HashMap<>();
        for (PolicyModule pm : policyModules) {
            var moduleName = pm.getModuleType().getId().toString();
            Long policyId = pm.getPoliciesConfig().getId();
            List<String> perms = permsByPolicy.getOrDefault(policyId, List.of());
            result.computeIfAbsent(moduleName, k -> new ArrayList<>()).addAll(perms);
        }

        // deduplicate
        result.replaceAll((module, perms) -> perms.stream().distinct().toList());
        return result;
    }

    //
//    @Override
//    public List<PoliciesResponseDTO> getRoleDetailsByRoleId(Long roleId) {
//        var policyRole = policyRoleRepository.findAllByRoleConfig_Id(roleId);
//        List<PoliciesConfig> policies = policyRole.stream().map(PolicyRole::getPoliciesConfig).toList();
//
//        List<Long> policyIds = policies.stream()
//                .map(PoliciesConfig::getId)
//                .toList();
//
//        List<PolicyModule> policyModules =
//                policyModuleRepository.findAllByPoliciesConfig_IdIn(policyIds);
//
//        List<PolicyPermission> policyPermissions =
//                policyPermissionRepository.findAllByPoliciesConfig_IdIn(policyIds);
//
//        Map<Long, List<ModuleRes>> modulesByPolicy =
//                policyModules.stream()
//                        .collect(Collectors.groupingBy(
//                                pm -> pm.getPoliciesConfig().getId(),
//                                Collectors.mapping(
//                                        pm -> ModuleRes.toMuleRes(pm.getModuleType()),
//                                        Collectors.toList()
//                                )
//                        ));
//
//        Map<Long, List<PermissionsResponseDTO>> permissionsByPolicy =
//                policyPermissions.stream()
//                        .collect(Collectors.groupingBy(
//                                pp -> pp.getPoliciesConfig().getId(),
//                                Collectors.mapping(
//                                        pp -> PermissionsResponseDTO
//                                                .toPermissionsResponseDTO(pp.getPermission()),
//                                        Collectors.toList()
//                                )
//                        ));
//
//        List<PoliciesResponseDTO> listResp = policies.stream()
//                .map(policy -> {
//
//                    var policyDto =
//                            PolicyConfiGRequestDTO.fromEntityToResponse(policy);
//
//                    return PoliciesResponseDTO.toResponseDTO(
//                            policyDto,
//                            permissionsByPolicy.getOrDefault(policy.getId(), List.of()),
//                            modulesByPolicy.getOrDefault(policy.getId(), List.of())
//                    );
//                })
//                .toList();
//        return listResp;
//    }
    @Override
    public List<PoliciesResponseDTO> getRoleDetailsByRoleId(Long roleId) {
        return roleDetailsQueryService.getRoleDetailsByRoleId(roleId);
    }

    @Override
    public List<ModuleTypeResponseDTO> getModulesByPolicyId(Long policyId) {
        var policyModules = policyModuleRepository.findAllByPoliciesConfig_Id(policyId);
        var pmodules = policyModules.stream().map(PolicyModule::getModuleType).toList();

        List<ModuleTypeResponseDTO> moduleResList = new ArrayList<>();
        for (PolicyModule pm : policyModules) {
            ModuleTypeResponseDTO moduleRes = new ModuleTypeResponseDTO();
            moduleRes.setId(pm.getModuleType().getId());
            moduleRes.setModuleName(pm.getModuleType().getModuleName());
            moduleRes.setReconType(pm.getModuleType().getReconType());
            moduleResList.add(moduleRes);
        }

        return moduleResList;
    }

    @Override
    public PoliciesCountResponse getPolicyStatusAnalytics() {
        return policiesRepository.getPoliciesStatusCount();
    }


    private String getCurrentUser() {
        return SecurityContextHolder.getContext().getAuthentication() == null ? "SYSTEM" : SecurityContextHolder.getContext().getAuthentication().getName();
    }
}
