package co.ke.emtechhousee.emtr.globaldraft;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigRepository;
import co.ke.emtechhousee.emtr.Auth.User.Request.ApprovalConfigRequest;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auth.UserPasswords.UserPassword;
import co.ke.emtechhousee.emtr.Auth.Utilities.PasswordGenerator;
import co.ke.emtechhousee.emtr.Auth.Utilities.PasswordUtil;
import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Auth.exceptions.UserNotFoundException;
import co.ke.emtechhousee.emtr.Auth.policies.PoliciesService;
import co.ke.emtechhousee.emtr.Auth.policies.RoleDetailsQueryService;
import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyModule;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyPermission;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PolicyModulePermissions;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.ModuleRes;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PermissionsResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PoliciesResponseDTO;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.*;
import co.ke.emtechhousee.emtr.MailComponent.MailService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.exceptions.custom.MakerCheckerFailException;
import co.ke.emtechhousee.emtr.notificationengine.NotificationService;
import co.ke.emtechhousee.emtr.notificationengine.enums.ActionTypes;
import co.ke.emtechhousee.emtr.notificationengine.enums.EntityType;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationChannel;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.Consants.SYSTEM_MODULES;
import co.ke.emtechhousee.emtr.exceptions.custom.MailServiceException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.notificationengine.requests.MakerRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.MessagingException;
import jakarta.transaction.Transactional;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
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
    private final PoliciesRepository policiesRepository;
    private final AuditTrailProvider audit;
    private final PolicyModuleRepository policyModuleRepository;
    private final PolicyPermissionRepository policyPermissionRepository;
    private final MailService mailService;
    private final PasswordGenerator passwordGenerator = new PasswordGenerator();
    private final PasswordUtil passwordUtil;
    private final SimpMessagingTemplate messagingTemplate;
private final RoleDetailsQueryService roleDetailsQueryService;
    private final PolicyRoleRepository policyRoleRepository;
    private final PermissionsRepository permissionsRepository;

    @Value("${application_link}")
    private String applicationLink;

    private final NotificationService notificationService;

//    private final MailService mailService;

    @Transactional
    public DraftTable createDraft(@NonNull Long entityId,
                                  @NonNull UpdateRecordsType updateRecordsType,
                                  @NonNull Object entity) {
        String serializedData;
        try {
            serializedData = objectMapper.writeValueAsString(entity);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize draft entity for entityId=" + entityId, e);
        }

        DraftTable draft = draftsRepository.findByEntityId(entityId)
                .map(existing -> {
                    existing.setUpdatedData(serializedData);
                    existing.setUpdateRecordsType(updateRecordsType);
                    return existing;
                })
                .orElseGet(() -> DraftTable.builder()
                        .entityId(entityId)
                        .updateRecordsType(updateRecordsType)
                        .updatedData(serializedData)
                        .build());
        draft.setMaker(getCurrentUser());

        return draftsRepository.save(draft);
    }
    @Transactional
    public List<DraftTable> createDraft(List<DraftRequest> draftRequests) {

        List<DraftTable> drafts = draftRequests.stream()
                .map(request -> {

                    String serializedData;

                    try {
                        serializedData = objectMapper.writeValueAsString(request.entity());
                    } catch (JsonProcessingException e) {
                        throw new RuntimeException(
                                "Failed to serialize draft entity for entityId=" + request.entityId(),
                                e
                        );
                    }

                    DraftTable draft = draftsRepository
                            .findByEntityId(request.entityId())
                            .map(existing -> {
                                existing.setUpdatedData(serializedData);
                                existing.setUpdateRecordsType(request.updateRecordsType());
                                return existing;
                            })
                            .orElseGet(() -> DraftTable.builder()
                                    .entityId(request.entityId())
                                    .updateRecordsType(request.updateRecordsType())
                                    .updatedData(serializedData)
                                    .build());

                    draft.setMaker(getCurrentUser());

                    return draft;
                })
                .toList();

        return draftsRepository.saveAll(drafts);
    }

    public <T> T getDraft(Long entityId, Class<T> clazz) {
        DraftTable draftTable = draftsRepository.findByEntityId(entityId)
                .orElseThrow(() -> new ResourceNotFoundException("Draft does not exist"));
//        if(draftTable.getMaker().equals(getCurrentUser())) {
//            throw new MakerCheckerFailException();
//        }
        try {
            return objectMapper.readValue(draftTable.getUpdatedData(), clazz);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to deserialize draft for entity: " + entityId, e);
        }
    }

    public Page<Object> searchDrafts(String entityId, UpdateRecordsType updateRecordsType, Pageable pageable) {
        Page<Object> data = draftsRepository.searchDrafts(entityId, updateRecordsType, pageable).map(dsp -> deserialize(dsp.getUpdatedData(), dsp.getUpdateRecordsType()));
        return data;
    }

    public Object getDraftById(Long id) {
        var draft = draftsRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Draft not found for id=" + id));
        return deserialize(draft.getUpdatedData(), draft.getUpdateRecordsType());
    }
    public List<Object> getDraftById(List<Long> ids) {

        var drafts = draftsRepository.findAllById(ids);

        return drafts.stream()
                .map(draft -> deserialize(
                        draft.getUpdatedData(),
                        draft.getUpdateRecordsType()
                ))
                .toList();
    }

    public void approveRecordsUpdated(ApprovalConfigRequest request,
                                      UpdateRecordsType updateRecordsType) {
        switch (updateRecordsType) {
            case USER -> approveUser(request);
            case ROLE -> approveRole(request);
            case POLICY -> approvePolicy(request);
        }
        var draft = draftsRepository.findByEntityId(request.entityId()).orElse(null);

        draftsRepository.deleteByEntityId(request.entityId());

        if (draft != null) {
            MakerRequest makerRequest = new MakerRequest();
            makerRequest.setChannel(NotificationChannel.BOTH);
            makerRequest.setEntityId(request.entityId().toString());
            makerRequest.setInitiatedBy(draft.getMaker());
            makerRequest.setMakerName(draft.getMaker());
            makerRequest.setStatus(request.approvalStatus().toString());
            makerRequest.setActionType(request.updateRecordsType().toString() + " UPDATE");
            makerRequest.setEntityName(resolveEntityName(request.entityId(), updateRecordsType));
            makerRequest.setRemarks(request.remarks());
            makerRequest.setReviewedAt(LocalDateTime.now().toString());
            notificationService.notifyMaker(makerRequest);
        }

    }

    // =========================================================================
    // USER APPROVAL
    // =========================================================================

    private void approveUser(ApprovalConfigRequest request) {
//    var draft=draftsRepository.findById(request.entityId()).orElseThrow(()-> new ResourceNotFoundException("Draft does not exist"));
        User user = findUserById(request.entityId());

        switch (user.getApprovalStatus()) {
            case PENDING_ONBOARDING_APPROVAL -> approveUserOnboarding(request);
            case PENDING_UPDATE_APPROVAL -> approveUserUpdate(request);
            case PENDING_DELETE_APPROVAL -> approveUserDelete(user, request);

            default -> throw new IllegalStateException(
                    "User is not in a pending approval state. Current status: " + user.getApprovalStatus());
        }
        if(request.approvalStatus()==ApprovalStatus.APPROVED) pushToWebsocketUser(user.getEmail(),user.getRoleConfig().getId());

        MakerRequest makerRequest = new MakerRequest();

        makerRequest.setChannel(NotificationChannel.BOTH);
//        makerRequest.setPermissionName("APPROVE_ROLE");

        makerRequest.setEntityId(request.entityId().toString());
//        makerRequest.setEntityType(EntityType.ROLE);
        makerRequest.setInitiatedBy(user.getMaker());

        makerRequest.setMakerName(user.getMaker());
        makerRequest.setStatus(request.approvalStatus().toString());
        makerRequest.setActionType(request.updateRecordsType().toString() + " UPDATE");
        makerRequest.setEntityName(user.getEmail());
        makerRequest.setRemarks(request.remarks());
        makerRequest.setReviewedAt(LocalDateTime.now().toString());
    }

    private void approveUserDelete(User user, ApprovalConfigRequest request) {
        if (request.approvalStatus().equals(ApprovalStatus.APPROVED)) {
            userRepository.deleteById(request.entityId());
        } else {
            user.setApprovalRemarks(request.remarks());
            user.setApprovalStatus(ApprovalStatus.REJECTED);
            userRepository.save(user);
        }
    }

    private void approveUserOnboarding(ApprovalConfigRequest approvalConfigRequest) {
        User user = findUserById(approvalConfigRequest.entityId());
        if (user.getMaker().equals(getCurrentUser())) {
            throw new IllegalStateException("You cannot review your own request");
        }
        var approvalStatus = approvalConfigRequest.approvalStatus();

        if (approvalStatus == ApprovalStatus.APPROVED) {
            user.setStatus("Active");
            String password = passwordGenerator.generatePassword();
            UserPassword userPassword = new UserPassword();
            userPassword.setPassword(passwordUtil.encode(password));
            List<UserPassword> userPasswords = new ArrayList<>();
            userPasswords.add(userPassword);

            user.setPasswords(userPasswords);

            try {
//                    if (production)
//                            CompletableFuture.runAsync(()->);
                mailService.sendEmail(user.getEmail(), NotificationType.PASSWORD,
                        NotificationType.PASSWORD.buildContent(Map.of(
                                "password", password, "username", user.getEmail(), "appLink", applicationLink
                        ))
                        , true);

                user = userRepository.save(user);

//                audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.CREATE, AuditEventStatus.SUCCESS, null, "Creating user:", user.getEmail(), "with role", roleConfig.getName());
//                res.set(AuthEntityResponse.builder().message("User created successfully").statusCode(HttpStatus.OK.value()).build());
            } catch (MailServiceException e) {
                audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.CREATE, AuditEventStatus.FAILED, null, "User account creation interrupted; mail service error while sending credentials to: " + user.getEmail());
                throw new MailServiceException("Unable to complete user creation. The system encountered an issue while sending the credentials notification email.");
            } catch (MessagingException e) {
                throw new RuntimeException(e);
            }
        }
        user.setApprovalStatus(approvalStatus);

        userRepository.save(user);
        log.info("User onboarding approval is {}for userId={}", approvalStatus, user.getId());
    }

    private void approveUserUpdate(ApprovalConfigRequest approvalConfigRequest) {
//    var draft=draftsRepository.findById(approvalConfigRequest.entityId()).orElseThrow(()-> new ResourceNotFoundException("Draft does not exist"));
        User user = findUserById(approvalConfigRequest.entityId());
        var approvalStatus = approvalConfigRequest.approvalStatus();


        if (approvalStatus == ApprovalStatus.APPROVED) {
            User userDraft = getDraft(approvalConfigRequest.entityId(), User.class);

            RoleConfig roleConfig = roleConfigRepository.findById(userDraft.getRoleConfig().getId())
                    .orElseThrow(() -> new UserNotFoundException("Role not found for draft userId=" + user.getId()));

            user.setFirstName(userDraft.getFirstName());
            user.setLastName(userDraft.getLastName());
            user.setEmail(userDraft.getEmail());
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

    private void approveRole(ApprovalConfigRequest request) {
        RoleConfig role = findRoleById(request.entityId());
        validateRoleNotLocked(role);

        switch (role.getApprovalStatus()) {
            case PENDING_ONBOARDING_APPROVAL -> approveRoleOnboarding(role, request.approvalStatus());
            case PENDING_UPDATE_APPROVAL -> approveRoleUpdate(role, request.approvalStatus());
            case PENDING_DELETE_APPROVAL -> approveRoleDelete(role, request.approvalStatus());
            default -> throw new IllegalStateException(
                    "Role is not in a pending approval state. Current status: " + role.getApprovalStatus());
        }
        if(request.approvalStatus()==ApprovalStatus.APPROVED) pushToWebsocketRole(role.getId());

    }

    private void approveRoleOnboarding(RoleConfig role, ApprovalStatus approvalStatus) {
        if (approvalStatus == ApprovalStatus.APPROVED) {
            role.setStatus(1);
        }
        if (role.getMaker().equals(getCurrentUser())) {
            throw new IllegalStateException("You cannot review your own request");
        }
        role.setApprovalStatus(approvalStatus);
        roleConfigRepository.save(role);
        log.info("Role onboarding approved for roleId={}", role.getId());
    }

    private void approveRoleDelete(RoleConfig role, ApprovalStatus approvalStatus) {
        if (approvalStatus == ApprovalStatus.APPROVED) {
            roleConfigRepository.deleteById(role.getId());
        }
        if (approvalStatus == ApprovalStatus.REJECTED) {
            role.setApprovalStatus(ApprovalStatus.REJECTED);
            roleConfigRepository.save(role);
        }
    }

    private void approveRoleUpdate(RoleConfig role, ApprovalStatus approvalStatus) {

        String adminEmail = getAuthenticatedUserEmail();
//        User targetUser   = findUserById(userEmail);

//        validateNotSelfReassignment(targetUser, adminEmail);

        RoleConfig roleDraft = getDraft(role.getId(), RoleConfig.class);

        role.setName(roleDraft.getName());
        role.setRoleDescription(roleDraft.getRoleDescription());
        // apply any other draft fields here e.g. role.setDescription(roleDraft.getDescription());
        role.setApprovalStatus(approvalStatus);
        roleConfigRepository.save(role);

        auditRoleUpdate(role.getName(), role.getName());

    }
    // ==================
    // POLICY APPROVAL
    // ==================

    private void approvePolicy(ApprovalConfigRequest request) {
        PoliciesConfig policy = findPolicyById(request.entityId());

        switch (policy.getApprovalStatus()) {
            case PENDING_ONBOARDING_APPROVAL -> approvePolicyOnboarding(policy, request);
            case PENDING_UPDATE_APPROVAL -> approvePolicyUpdate(policy, request);
            case PENDING_DELETE_APPROVAL -> approvePolicyDelete(policy, request);
            default -> throw new IllegalStateException(
                    "Policy is not in a pending approval state. Current status: " + policy.getApprovalStatus());
        }
        if(request.approvalStatus()==ApprovalStatus.APPROVED) pushToWebsocketPolicy(policy.getId());

    }

    private void approvePolicyDelete(PoliciesConfig policy, ApprovalConfigRequest approvalConfigRequest) {
        if (approvalConfigRequest.approvalStatus() == ApprovalStatus.APPROVED) {
            policiesRepository.findById(policy.getId());
        } else if (approvalConfigRequest.approvalStatus() == ApprovalStatus.REJECTED) {
            policy.setApprovalStatus(ApprovalStatus.REJECTED);
            policiesRepository.save(policy);

        }
    }

    private void approvePolicyOnboarding(PoliciesConfig policy, ApprovalConfigRequest approvalConfigRequest) {

        if (approvalConfigRequest.approvalStatus() == ApprovalStatus.APPROVED) {
            policy.setApprovalStatus(ApprovalStatus.APPROVED);
            policy.setPoliciesStatus(PoliciesStatus.ACTIVE);
            policiesRepository.save(policy);
            log.info("Policy onboarding approved for policyId={}", policy.getId());
        } else if (approvalConfigRequest.approvalStatus() == ApprovalStatus.REJECTED) {
            policy.setApprovalStatus(ApprovalStatus.REJECTED);
            policiesRepository.save(policy);
        }

    }

    private void approvePolicyUpdate(PoliciesConfig policy, ApprovalConfigRequest approvalConfigRequest) {
        var policyDraft = getDraft(policy.getId(), PolicyModulePermissions.class);

        log.warn("Policy draft    {}", policyDraft);
//        Set<Long> permissionIds = extractPermissionIds(policyDraft.);
//        Set<Long> moduleIds     = extractModuleIds(policyDraft);
        if (approvalConfigRequest.approvalStatus() == ApprovalStatus.APPROVED) {


            policy.setPolicyName(policyDraft.policiesConfig().getPolicyName());
            policy.setPolicyDescription(policyDraft.policiesConfig().getPolicyDescription());
            policy.setNumberOfPermissions(policyDraft.permissionIds() == null ? 0 : policyDraft.permissionIds().size());
//        policy.setPoliciesStatus(policyDraft.permissionIds() == null ? PoliciesStatus.INACTIVE : PoliciesStatus.ACTIVE);
            policy.setApprovalStatus(ApprovalStatus.APPROVED);

            updatePolicyPermissions(policy, policyDraft.permissionIds());
            updatePolicyModules(policy, policyDraft.moduleTypesIds());
            policiesRepository.save(policy);
            log.info("Policy update approved for policyId={}", policy.getId());
        } else if (approvalConfigRequest.approvalStatus() == ApprovalStatus.REJECTED) {
            policy.setApprovalStatus(ApprovalStatus.REJECTED);
            policiesRepository.save(policy);

        }
    }

    // =================================
    // POLICY PERMISSION / MODULE SYNC
    // =================================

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
//                        Permissions permission = new Permissions();
                        Permissions permission = permissionsRepository.getReferenceById(permissionId);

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
//        if (role.getStatus() == 0) {
//            throw new IllegalStateException("You cannot approve a locked role: roleId=" + role.getId());
//        }
    }

    private void validateNotSelfReassignment(User targetUser, String adminEmail) {
        if (targetUser.getEmail().trim().equalsIgnoreCase(adminEmail.trim())) {
            audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE,
                    AuditEventStatus.FAILED, null,
                    "Failed attempt to update own role for user:", targetUser.getEmail());
            throw new IllegalArgumentException("You cannot re-assign yourself a role");
        }
    }

    private void auditRoleUpdate(String oldRoleName, String newRoleName) {
        Map<String, Object> changes = Map.of(
                "role", Map.of("from", oldRoleName, "to", newRoleName)
        );

    }

    private Set<Long> extractPermissionIds(PoliciesResponseDTO dto) {
        return dto.permissions() == null ? Set.of() : dto.permissions().stream()
                .map(PermissionsResponseDTO::id)
                .collect(Collectors.toSet());
    }

    private Set<Long> extractModuleIds(PoliciesResponseDTO dto) {
        return dto.modules() == null ? Set.of() : dto.modules().stream()
                .map(ModuleRes::id)
                .collect(Collectors.toSet());
    }


    private Object deserialize(String updateData, UpdateRecordsType updateRecordsType) {
        try {
            Class<?> clazz = resolveClass(updateRecordsType);
            return objectMapper.readValue(updateData, clazz);
        } catch (Exception e) {
            throw new ResourceNotFoundException("Failed to deserialize draft data");
        }
    }

    private Class<?> resolveClass(UpdateRecordsType type) {
        return switch (type) {
            case USER -> User.class;
            case ROLE -> RoleConfig.class;
            case POLICY -> PolicyModulePermissions.class;
            case TRANSACTIONS -> Transactions.class;
            default -> throw new IllegalArgumentException("Unsupported type: " + type);
        };
    }

    private String resolveEntityName(Long entityId, UpdateRecordsType type) {
        return switch (type) {
            case USER -> userRepository.findById(entityId)
                    .map(User::getEmail).orElse("User #" + entityId);
            case ROLE -> roleConfigRepository.findById(entityId)
                    .map(RoleConfig::getName).orElse("Role #" + entityId);
            case POLICY -> policiesRepository.findById(entityId)
                    .map(p -> p.getPolicyName()).orElse("Policy #" + entityId);
            default -> type.toString();
        };
    }
//    private void pushToWebsocketUser(Long roleId){
//
//        messagingTemplate.convertAndSendToUser(roleId.toString(),
//                "/queue/profile-updates",
//               roleDetailsQueryService.getRoleDetailsByRoleId(roleId));
//
//        log.debug("sent to particular user {}",roleId);
//    }
//
//    private void pushToWebsocket(Long policyId) {
//        List<Long> affectedRoleIds = getAffectedRoleIds(policyId);
//
//        affectedRoleIds.forEach(roleId -> {
//            messagingTemplate.convertAndSend(
//                    "/topic/role-updates/" + roleId,
//                    roleDetailsQueryService.getRoleDetailsByRoleId(roleId)
//            );
//            log.debug("sent to topic {}", roleId);
//        });
//    }

    public void pushToWebsocketUser(String username, Long roleId) {
        messagingTemplate.convertAndSendToUser(
                username,
                "/queue/profile-updates",
                roleDetailsQueryService.getRoleDetailsByRoleId(roleId)
        );
        log.debug("sent to particular user {}", username);
    }


    public void pushToWebsocketRole(Long roleId) {
        messagingTemplate.convertAndSend(
                "/topic/role-updates/" + roleId,
                roleDetailsQueryService.getRoleDetailsByRoleId(roleId)
        );
        log.debug("sent to topic role-updates/{}", roleId);
////        kindly remove this log for overhead
//        log.debug("payload {}",roleDetailsQueryService.getRoleDetailsByRoleId(roleId)
//        );
    }

    public void pushToWebsocketPolicy(Long policyId) {
        List<Long> affectedRoleIds = getAffectedRoleIds(policyId);
        affectedRoleIds.forEach(this::pushToWebsocketRole);
    }

    private String getCurrentUser() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    private List<Long> getAffectedRoleIds(Long policyId) {
        return policyRoleRepository.findAllByPoliciesConfig_id(policyId)
                .stream()
                .map(pr -> pr.getRoleConfig().getId())
                .distinct()
                .toList();
    }
}