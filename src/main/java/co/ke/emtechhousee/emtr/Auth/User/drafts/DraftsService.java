package co.ke.emtechhousee.emtr.Auth.User.drafts;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigRepository;
import co.ke.emtechhousee.emtr.Auth.User.Request.ApprovalConfigRequest;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Auth.exceptions.UserNotFoundException;
import co.ke.emtechhousee.emtr.Auth.policies.PoliciesService;
import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyModule;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyPermission;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.ModuleRes;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PermissionsResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PoliciesResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PermissionsRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PoliciesRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyModuleRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyPermissionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services.ModuleConfigService;
import co.ke.emtechhousee.emtr.Utils.Consants.SYSTEM_MODULES;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class DraftsService {

    private final DraftsRepository draftsRepository;
    private final ObjectMapper objectMapper;
    private final UserRepository userRepository;
    private final RoleConfigRepository roleConfigRepository;
    private final PoliciesService policiesService;
    private final PoliciesRepository policiesRepository;
    private final AuditTrailProvider audit;
    private final PermissionsRepository permissionsRepository;
    private final ModuleConfigService moduleConfigService;
    private final PolicyModuleRepository policyModuleRepository;
    private final PolicyPermissionRepository policyPermissionRepository;

    // =========================================================================
    // PUBLIC API
    // =========================================================================

    public DraftTable createDraft(@NonNull Long entityId,
                                  @NonNull UpdateRecordsType updateRecordsType,
                                  String updatedData) {
        DraftTable userDraft = DraftTable.builder()
                .entityId(entityId)
                .updateRecordsType(updateRecordsType)
                .updatedData(updatedData)
                .build();
        return draftsRepository.save(userDraft);
    }

    public <T> T getDraft(Long entityId, Class<T> clazz) {
        DraftTable draftTable = draftsRepository.findById(entityId)
                .orElseThrow(() -> new ResourceNotFoundException("Draft does not exist"));
        try {
            return objectMapper.readValue(draftTable.getUpdatedData(), clazz);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to deserialize draft for entity: " + entityId, e);
        }
    }

    public void approveRecordsUpdated(ApprovalConfigRequest request,
                                      UpdateRecordsType updateRecordsType,
                                      String userEmail) {
        switch (updateRecordsType) {
            case USER   -> approveUser(request);
            case ROLE   -> approveRole(request, userEmail);
            case POLICY -> approvePolicy(request);
        }
    }

    // =========================================================================
    // USER APPROVAL
    // =========================================================================

    private void approveUser(ApprovalConfigRequest request) {
        User user = findUserById(request.entityId());

        switch (user.getApprovalStatus()) {
            case PENDING_ONBOARDING_APPROVAL -> approveUserOnboarding(user,request.approvalStatus());
            case PENDING_UPDATE_APPROVAL     -> approveUserUpdate(user,request.approvalStatus());
            default -> throw new IllegalStateException(
                    "User is not in a pending approval state. Current status: " + user.getApprovalStatus());
        }
    }

    private void approveUserOnboarding(User user,ApprovalStatus approvalStatus) {
        if (approvalStatus == ApprovalStatus.APPROVED) {
        user.setStatus("Active");
        }
        user.setApprovalStatus(approvalStatus);
        userRepository.save(user);
        log.info("User onboarding approval is {}for userId={}",approvalStatus, user.getId());
    }

    private void approveUserUpdate(User user,ApprovalStatus approvalStatus) {
        if (approvalStatus == ApprovalStatus.APPROVED) {
            User userDraft = getDraft(user.getId(), User.class);

            RoleConfig roleConfig = roleConfigRepository.findById(userDraft.getRoleConfig().getId())
                    .orElseThrow(() -> new UserNotFoundException("Role not found for draft userId=" + user.getId()));

            user.setFirstName(userDraft.getFirstName());
            user.setLastName(userDraft.getLastName());
            user.setApprovalRemarks(userDraft.getApprovalRemarks());
            user.setRoleConfig(roleConfig);
        }
            user.setApprovalStatus(approvalStatus);
            userRepository.save(user);
            log.info("User update approved for userId={}", user.getId());

    }

    // =========================================================================
    // ROLE APPROVAL
    // =========================================================================

    private void approveRole(ApprovalConfigRequest request, String userEmail) {
        RoleConfig role = findRoleById(request.entityId());
        validateRoleNotLocked(role);

        switch (role.getApprovalStatus()) {
            case PENDING_ONBOARDING_APPROVAL -> approveRoleOnboarding(role,request.approvalStatus());
            case PENDING_UPDATE_APPROVAL     -> approveRoleUpdate(role, userEmail,request.approvalStatus());
            default -> throw new IllegalStateException(
                    "Role is not in a pending approval state. Current status: " + role.getApprovalStatus());
        }
    }

    private void approveRoleOnboarding(RoleConfig role,ApprovalStatus approvalStatus) {
        if(approvalStatus == ApprovalStatus.APPROVED) {
            role.setStatus(1);
        }
        role.setApprovalStatus(approvalStatus);
        roleConfigRepository.save(role);
        log.info("Role onboarding approved for roleId={}", role.getId());
    }

    private void approveRoleUpdate(RoleConfig role, String userEmail) {
        String adminEmail = getAuthenticatedUserEmail();
        User targetUser   = findUserByEmail(userEmail);

        validateNotSelfReassignment(targetUser, adminEmail);

        RoleConfig roleDraft   = getDraft(role.getId(), RoleConfig.class);
        String     oldRoleName = targetUser.getRoleConfig().getName(); // capture BEFORE mutation

        role.setName(roleDraft.getName());
        // apply any other draft fields here e.g. role.setDescription(roleDraft.getDescription());
        role.setApprovalStatus(ApprovalStatus.APPROVED);
        roleConfigRepository.save(role);

        targetUser.setRoleConfig(role);
        userRepository.save(targetUser);

        auditRoleUpdate(targetUser, oldRoleName, role.getName());
        log.info("Role update approved for roleId={}, assigned to userId={}", role.getId(), targetUser.getId());
    }

    // =========================================================================
    // POLICY APPROVAL
    // =========================================================================

    private void approvePolicy(ApprovalConfigRequest request) {
        PoliciesConfig policy = findPolicyById(request.entityId());

        switch (policy.getApprovalStatus()) {
            case PENDING_ONBOARDING_APPROVAL -> approvePolicyOnboarding(policy);
            case PENDING_UPDATE_APPROVAL     -> approvePolicyUpdate(policy);
            default -> throw new IllegalStateException(
                    "Policy is not in a pending approval state. Current status: " + policy.getApprovalStatus());
        }
    }

    private void approvePolicyOnboarding(PoliciesConfig policy) {
        policy.setApprovalStatus(ApprovalStatus.APPROVED);
        policy.setPoliciesStatus(PoliciesStatus.ACTIVE);
        policiesRepository.save(policy);
        log.info("Policy onboarding approved for policyId={}", policy.getId());
    }

    private void approvePolicyUpdate(PoliciesConfig policy) {
        PoliciesResponseDTO policyDraft = getDraft(policy.getId(), PoliciesResponseDTO.class);

        Set<Long> permissionIds = extractPermissionIds(policyDraft);
        Set<Long> moduleIds     = extractModuleIds(policyDraft);

        policy.setPolicyName(policyDraft.policyDetails().policyName());
        policy.setPolicyDescription(policyDraft.policyDetails().policyDescription());
        policy.setNumberOfPermissions(permissionIds.size());
        policy.setPoliciesStatus(permissionIds.isEmpty() ? PoliciesStatus.INACTIVE : PoliciesStatus.ACTIVE);
        policy.setApprovalStatus(ApprovalStatus.APPROVED);

        updatePolicyPermissions(policy, permissionIds);
        updatePolicyModules(policy, moduleIds);
        policiesRepository.save(policy);
        log.info("Policy update approved for policyId={}", policy.getId());
    }

    // =========================================================================
    // POLICY PERMISSION / MODULE SYNC
    // =========================================================================

    private void updatePolicyPermissions(PoliciesConfig policy, Set<Long> incomingPermissionIds) {
        Long policyId = policy.getId();

        Set<Long> existingPermissionIds = policyPermissionRepository
                .findByPoliciesConfig_Id(policyId)
                .stream()
                .map(pp -> pp.getPermission().getId())
                .collect(Collectors.toSet());

        if (existingPermissionIds.equals(incomingPermissionIds)) return;

        if (incomingPermissionIds == null || incomingPermissionIds.isEmpty()) {
            policyPermissionRepository.deleteByPoliciesConfig_Id(policyId);
            return;
        }

        Set<Long> toRemove = new HashSet<>(existingPermissionIds);
        toRemove.removeAll(incomingPermissionIds);

        Set<Long> toAdd = new HashSet<>(incomingPermissionIds);
        toAdd.removeAll(existingPermissionIds);

        if (!toRemove.isEmpty()) {
            policyPermissionRepository.deleteByPoliciesConfig_IdAndPermission_IdIn(policyId, toRemove);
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

        Set<Long> existingModuleIds = policyModuleRepository
                .findAllByPoliciesConfig_Id(policyId)
                .stream()
                .map(pm -> pm.getModuleType().getId())
                .collect(Collectors.toSet());

        if (existingModuleIds.equals(incomingModuleIds)) return;

        if (incomingModuleIds == null || incomingModuleIds.isEmpty()) {
            policyModuleRepository.deleteByPoliciesConfig_Id(policyId);
            return;
        }

        Set<Long> toRemove = new HashSet<>(existingModuleIds);
        toRemove.removeAll(incomingModuleIds);

        Set<Long> toAdd = new HashSet<>(incomingModuleIds);
        toAdd.removeAll(existingModuleIds);

        if (!toRemove.isEmpty()) {
            policyModuleRepository.deleteByPoliciesConfig_IdAndModuleType_IdIn(policyId, toRemove);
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

    // =========================================================================
    // SHARED HELPERS — lookups, validation, audit
    // =========================================================================

    private User findUserById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException("User not found for id=" + id));
    }

    private User findUserByEmail(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException("User not found for email=" + email));
    }

    private RoleConfig findRoleById(Long id) {
        return roleConfigRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException("Role not found for id=" + id));
    }

    private PoliciesConfig findPolicyById(Long id) {
        return policiesRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Policy not found for id=" + id));
    }

    private String getAuthenticatedUserEmail() {
        return ((User) SecurityContextHolder.getContext()
                .getAuthentication().getPrincipal()).getEmail();
    }

    private void validateRoleNotLocked(RoleConfig role) {
        if (role.getStatus() == 0) {
            throw new IllegalStateException("You cannot approve a locked role: roleId=" + role.getId());
        }
    }

    private void validateNotSelfReassignment(User targetUser, String adminEmail) {
        if (targetUser.getEmail().trim().equalsIgnoreCase(adminEmail.trim())) {
            audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE,
                    AuditEventStatus.FAILED, null,
                    "Failed attempt to update own role for user:", targetUser.getEmail());
            throw new IllegalArgumentException("You cannot re-assign yourself a role");
        }
    }

    private void auditRoleUpdate(User targetUser, String oldRoleName, String newRoleName) {
        Map<String, Object> changes = Map.of(
                "role", Map.of("from", oldRoleName, "to", newRoleName)
        );
        audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE,
                AuditEventStatus.SUCCESS, changes,
                "Updated role for user:", targetUser.getEmail());
    }

    private Set<Long> extractPermissionIds(PoliciesResponseDTO dto) {
        return dto.permissions().stream()
                .map(PermissionsResponseDTO::id)
                .collect(Collectors.toSet());
    }

    private Set<Long> extractModuleIds(PoliciesResponseDTO dto) {
        return dto.modules().stream()
                .map(ModuleRes::id)
                .collect(Collectors.toSet());
    }
}