package co.ke.emtechhousee.emtr.Auth.Role;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import co.ke.emtechhousee.emtr.Audit.service.AuditEventService;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.AuthEntityResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.Role.RoleResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.Role.RolesResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Role.RoleAccessRights;
import co.ke.emtechhousee.emtr.Auth.Data.Role.RoleData;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.CountService;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.enums.CountEntityType;
import co.ke.emtechhousee.emtr.Auth.Role.enums.AccessRight;
import co.ke.emtechhousee.emtr.globaldraft.DraftsService;
import co.ke.emtechhousee.emtr.globaldraft.UpdateRecordsType;
import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyRole;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PolicyConfiGRequestDTO;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PoliciesRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyRoleRepository;
import co.ke.emtechhousee.emtr.notificationengine.NotificationService;
import co.ke.emtechhousee.emtr.notificationengine.enums.ActionTypes;
import co.ke.emtechhousee.emtr.notificationengine.enums.EntityType;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationChannel;
import co.ke.emtechhousee.emtr.notificationengine.requests.CheckerRequest;
import jakarta.transaction.Transactional;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class RoleConfigService {
    private final RoleConfigRepository roleConfigRepository;
    private final AuditEventService auditEvent;
    private final PolicyRoleRepository policyRoleRepository;
    private final PoliciesRepository policiesRepository;
    private final DraftsService draftsService;
    private final CountService countService;
    private final NotificationService notificationService;


    public List<RoleAccessRights> accessRights() {
        return Arrays.stream(AccessRight.values())
                .map(s -> RoleAccessRights.builder().name(s.getName()).category(s.getCategory()).subCategory(s.getSubCategory()).accessRights(s).build())
                .collect(Collectors.toList());
    }

    public AuthEntityResponse seedRole(@NonNull String name, Set<Long> policyIds, String description) {
        AuthEntityResponse response;

        if (roleConfigRepository.findByName(name).isPresent()) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "ROLE_CREATED",
                    String.format("Role creation failed - role with name '%s' already exists", name),
                    "Role", null, name, (Map<String,Object>) null);
            throw new RuntimeException("Role with name: " + name + " already exists");
        }

        RoleConfig roleConfig = new RoleConfig();
        roleConfig.setName(name);
        roleConfig.setRoleDescription(description);
        roleConfig.setStatus(1);
        roleConfig.setApprovalStatus(ApprovalStatus.APPROVED);
        roleConfig = roleConfigRepository.save(roleConfig);

        createPolicyRoles(policyIds, roleConfig);
        response = AuthEntityResponse.builder().statusCode(HttpStatus.CREATED.value()).message("Role created successfully !").build();
        log.info("Role created successfully");
        
        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ROLE_CREATED",
                String.format("Role '%s' seeded and auto-approved - %d policies assigned", name, policyIds != null ? policyIds.size() : 0),
                "Role", "role_" + roleConfig.getId(), roleConfig.getName(), Map.of(
                        "roleId", roleConfig.getId(),
                        "name", roleConfig.getName(),
                        "description", description != null ? description : "",
                        "status", "Active",
                        "policyCount", policyIds != null ? policyIds.size() : 0
                ));
        countService.calculateCounts(roleConfigRepository.getRoleCounts(), CountEntityType.ROLE);
        return response;
    }

    public AuthEntityResponse createRole(@NonNull String name, Set<Long> policyIds, String description) {
        AuthEntityResponse response;

        if (roleConfigRepository.findByName(name).isPresent()) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "ROLE_CREATED",
                    String.format("Role creation failed - role with name '%s' already exists", name),
                    "Role", null, name, (Map<String,Object>) null);
            throw new RuntimeException("Role with name: " + name + " already exists");
        }

        RoleConfig roleConfig = new RoleConfig();
        roleConfig.setName(name);
        roleConfig.setRoleDescription(description);
        roleConfig.setStatus(0);
        roleConfig.setApprovalStatus(ApprovalStatus.PENDING_ONBOARDING_APPROVAL);
        roleConfig = roleConfigRepository.save(roleConfig);

        createPolicyRoles(policyIds, roleConfig);
        response = AuthEntityResponse.builder().statusCode(HttpStatus.CREATED.value()).message("Role created successfully !").build();
        log.info("Role created successfully");
        
        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ROLE_CREATED",
                String.format("Role '%s' created and submitted for approval", name),
                "Role", "role_" + roleConfig.getId(), roleConfig.getName(), Map.of(
                        "roleId", roleConfig.getId(),
                        "name", roleConfig.getName(),
                        "description", description != null ? description : "",
                        "status", roleConfig.getStatus(),
                        "approvalStatus", roleConfig.getApprovalStatus().name(),
                        "policyCount", policyIds != null ? policyIds.size() : 0
                ));
        countService.calculateCounts(roleConfigRepository.getRoleCounts(), CountEntityType.ROLE);

        CheckerRequest req = new CheckerRequest();
        req.setChannel(NotificationChannel.BOTH);
        req.setPermissionName("APPROVE_ROLE");

        req.setEntityId(roleConfig.getId().toString());
        req.setEntityType(EntityType.ROLE);
        req.setInitiatedBy(roleConfig.getMaker());

        req.setMakerName(roleConfig.getMaker());
        req.setActionType(ActionTypes.APPROVE_ROLE.toString());
        req.setEntityName(roleConfig.getName());
        req.setDescription("Role Onboarding approval for " + roleConfig.getName());
        req.setSubmittedAt(LocalDateTime.now().toString());
        req.setAppLink("/admin/roles/view/" + roleConfig.getId());
        notificationService.notifyChecker(req);
        return response;
    }

    @Transactional
    public AuthEntityResponse updateRole(@NonNull Long id, @NonNull String name, @NonNull Set<Long> policyIds, @NonNull String description) {
        AtomicReference<AuthEntityResponse> res = new AtomicReference<>();
        var roleEntity = roleConfigRepository.findById(id);
        roleEntity.ifPresentOrElse(role -> {
            AtomicReference<RoleConfig> roleConfig = new AtomicReference<>(role);

            if (roleConfig.get().getStatus().compareTo(1) == 0) {
                // Capture BEFORE state (original object)
                RoleConfig before = new RoleConfig();
                before.setId(roleConfig.get().getId());
                before.setName(roleConfig.get().getName());
                before.setRoleDescription(roleConfig.get().getRoleDescription());
                before.setStatus(roleConfig.get().getStatus());
                before.setApprovalStatus(roleConfig.get().getApprovalStatus());
                
                // Create AFTER state with changes
                RoleConfig draftSnapshot = new RoleConfig();
                draftSnapshot.setId(roleConfig.get().getId());
                draftSnapshot.setName(name);
                draftSnapshot.setRoleDescription(description);
                draftSnapshot.setStatus(roleConfig.get().getStatus());
                draftSnapshot.setApprovalStatus(ApprovalStatus.PENDING_UPDATE_APPROVAL);
                
                // Apply changes to actual entity
                roleConfig.get().setName(name);
                roleConfig.get().setRoleDescription(description);
                roleConfig.get().setApprovalStatus(ApprovalStatus.PENDING_UPDATE_APPROVAL);
                roleConfig.set(this.roleConfigRepository.save(roleConfig.get()));
                
                var draft = draftsService.createDraft(id, UpdateRecordsType.ROLE, draftSnapshot);
                log.info("Role updated successfully");

                // Meta is for workflow context only - NOT field changes
                Map<String, Object> meta = new HashMap<>();
                meta.put("draftId", draft.getId());
                meta.put("approvalAction", "UPDATE_SUBMITTED");
                meta.put("requiresApproval", true);

                // Log with before, after, meta - auto-diff computes field changes
                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ROLE_MODIFIED",
                        String.format("Role '%s' updated and submitted for approval", roleConfig.get().getName()),
                        "Role", "role_" + roleConfig.get().getId(), roleConfig.get().getName(),
                        before, draftSnapshot, meta);
                        
                updatePolicyRoles(policyIds, role);
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.OK.value()).message("Role updated successfully").build());
            } else {
                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "ROLE_MODIFIED",
                        String.format("Role '%s' update failed - role is not active", roleConfig.get().getName()),
                        "Role", "role_" + id, roleConfig.get().getName(), (Map<String,Object>) null);
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("Role with the id %s is not active", id)).build());
                log.warn("Role with the id {} is not active", id);
            }
        }, () -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "ROLE_MODIFIED",
                    String.format("Role update failed - role with id %s not found", id),
                    "Role", "role_" + id, null, (Map<String,Object>) null);
            res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("Role with the id %s not found", id)).build());
        });
        countService.calculateCounts(roleConfigRepository.getRoleCounts(), CountEntityType.ROLE);
        return res.get();
    }

    public AuthEntityResponse activateRole(@NonNull Long id) {
        AtomicReference<AuthEntityResponse> res = new AtomicReference<>();

        this.roleConfigRepository.findById(id).ifPresentOrElse(role -> {
            AtomicReference<RoleConfig> roleConfig = new AtomicReference<>(role);

            if (roleConfig.get().getStatus().compareTo(1) != 0) {
                // Capture before state
                RoleConfig before = new RoleConfig();
                before.setId(roleConfig.get().getId());
                before.setName(roleConfig.get().getName());
                before.setStatus(roleConfig.get().getStatus());
                
                // Apply change
                roleConfig.get().setStatus(1);
                roleConfig.set(this.roleConfigRepository.save(roleConfig.get()));

                // Capture after state
                RoleConfig after = new RoleConfig();
                after.setId(roleConfig.get().getId());
                after.setName(roleConfig.get().getName());
                after.setStatus(roleConfig.get().getStatus());

                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ROLE_ACTIVATED",
                        String.format("Role '%s' activated", roleConfig.get().getName()),
                        "Role", "role_" + roleConfig.get().getId(), roleConfig.get().getName(),
                        before, after, (Map<String,Object>) null);
                log.info("Role activated successfully");

                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.OK.value()).message("Role activated successfully").build());
            } else {
                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "ROLE_ACTIVATED",
                        String.format("Role '%s' activation failed - role is already active", roleConfig.get().getName()),
                        "Role", "role_" + roleConfig.get().getId(), roleConfig.get().getName(), (Map<String,Object>) null);
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message("Selected role is active").build());
            }
        }, () -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "ROLE_ACTIVATED",
                    String.format("Role activation failed - role with id %s not found", id),
                    "Role", "role_" + id, null, (Map<String,Object>) null);
            res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("Role with the id %s not found", id)).build());
        });

        return res.get();
    }

    public AuthEntityResponse deactivateRole(@NonNull Long id) {
        AtomicReference<AuthEntityResponse> res = new AtomicReference<>();

        this.roleConfigRepository.findById(id).ifPresentOrElse(role -> {
            AtomicReference<RoleConfig> roleConfig = new AtomicReference<>(role);

            if (roleConfig.get().getStatus().compareTo(1) == 0) {
                // Capture before state
                RoleConfig before = new RoleConfig();
                before.setId(roleConfig.get().getId());
                before.setName(roleConfig.get().getName());
                before.setStatus(roleConfig.get().getStatus());
                
                // Apply change
                roleConfig.get().setStatus(0);
                roleConfig.set(this.roleConfigRepository.save(roleConfig.get()));
                log.info("Role deactivated successfully");
                
                // Capture after state
                RoleConfig after = new RoleConfig();
                after.setId(roleConfig.get().getId());
                after.setName(roleConfig.get().getName());
                after.setStatus(roleConfig.get().getStatus());

                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ROLE_DEACTIVATED",
                        String.format("Role '%s' deactivated", roleConfig.get().getName()),
                        "Role", "role_" + roleConfig.get().getId(), roleConfig.get().getName(),
                        before, after, (Map<String,Object>) null);

                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.OK.value()).message("Role deactivated successfully").build());
            } else {
                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "ROLE_DEACTIVATED",
                        String.format("Role '%s' deactivation failed - role is already inactive", roleConfig.get().getName()),
                        "Role", "role_" + roleConfig.get().getId(), roleConfig.get().getName(), (Map<String,Object>) null);
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message("Selected role is already inactive").build());
                log.warn("Selected role is already inactive");
            }
        }, () -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "ROLE_DEACTIVATED",
                    String.format("Role deactivation failed - role with id %s not found", id),
                    "Role", "role_" + id, null, (Map<String,Object>) null);
            res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("Role with the id %s not found", id)).build());
        });
        countService.calculateCounts(roleConfigRepository.getRoleCounts(), CountEntityType.ROLE);

        return res.get();
    }

    public RolesResponse getRolesPaginated(ApprovalStatus approvalStatus, Integer status, String searchTerm, Pageable pageable) {

        Page<RoleData> rolesData = this.roleConfigRepository.searchRoleConfig(status, approvalStatus, searchTerm, pageable)
                .map(roleConfig -> {
                    RoleData roleData = RoleData.builder()
                            .id(roleConfig.getId())
                            .name(roleConfig.getName())
                            .status(roleConfig.getStatus())
                            .creationDate(roleConfig.getCreationDate())
                            .updateDate(roleConfig.getUpdateDate())
                            .description(roleConfig.getRoleDescription())
                            .approvalStatus(roleConfig.getApprovalStatus())
                            .build();

                    roleData.setPolicyDetails(getPolicyRoles(roleConfig));
                    return roleData;
                });

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ROLE_VIEWED",
                String.format("Roles list viewed - %d records", rolesData.getTotalElements()),
                "Role", null, null, (Map<String,Object>) null);

        return RolesResponse.builder()
                .status(HttpStatus.OK.value())
                .message(rolesData.isEmpty() ? "No Roles Found" : "Roles Found")
                .roles(rolesData)
                .build();
    }

    public RoleResponse getRolesById(@NonNull Long id) {
        AtomicReference<RoleResponse> roleResponse = new AtomicReference<>();

        this.roleConfigRepository.findById(id).ifPresentOrElse(roleConfig -> {
            RoleData roleData = RoleData.builder()
                    .id(roleConfig.getId())
                    .name(roleConfig.getName())
                    .status(roleConfig.getStatus())
                    .creationDate(roleConfig.getCreationDate())
                    .updateDate(roleConfig.getUpdateDate())
                    .description(roleConfig.getRoleDescription())
                    .approvalStatus(roleConfig.getApprovalStatus())
                    .build();

            List<PolicyConfiGRequestDTO> policies = new ArrayList<>();
            policies = getPolicyRoles(roleConfig);

            roleData.setPolicyDetails(policies);
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ROLE_VIEWED",
                    String.format("Role '%s' viewed", roleConfig.getName()),
                    "Role", "role_" + id, roleConfig.getName(), (Map<String,Object>) null);
            roleResponse.set(RoleResponse.builder().status(HttpStatus.OK.value()).message("Role Found").role(roleData).build());
        }, () -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "ROLE_VIEWED",
                    String.format("Role view failed - role with id %s not found", id),
                    "Role", "role_" + id, null, (Map<String,Object>) null);
            log.warn("Role with the id {} not found", id);
        });

        return roleResponse.get();
    }

    public RolesResponse getRolesByStatus(@NonNull Integer status, Pageable pageable) {

        Page<RoleData> rolesData = this.roleConfigRepository.findByStatus(status, pageable)
                .map(this::roleDataMapper);

        if (rolesData.isEmpty()) {
            return RolesResponse.builder()
                    .status(HttpStatus.NOT_FOUND.value())
                    .message("No Roles Found")
                    .build();
        }

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ROLE_VIEWED",
                String.format("Roles by status %s viewed - %d records", status == 1 ? "Active" : "Inactive", rolesData.getTotalElements()),
                "Role", null, null, (Map<String,Object>) null);

        return RolesResponse.builder()
                .status(HttpStatus.OK.value())
                .message("Roles Found")
                .roles(rolesData)
                .build();
    }

    private void createPolicyRoles(Set<Long> policyIds, RoleConfig role) {
        var policies = policiesRepository.findAllById(policyIds);
        policies.forEach(policy ->
                policy.setPoliciesStatus(PoliciesStatus.ACTIVE)
        );
        var policyRoles = new ArrayList<PolicyRole>();
        for (PoliciesConfig policy : policies) {
            var polRole = PolicyRole.builder()
                    .policiesConfig(policy)
                    .roleConfig(role).build();
            policyRoles.add(polRole);
        }

        policyRoleRepository.saveAll(policyRoles);
        policiesRepository.saveAll(policies);
    }

    public List<PolicyConfiGRequestDTO> getPolicyRoles(RoleConfig role) {
        var policyRole = policyRoleRepository.findAllByRoleConfig_Id(role.getId());
//        log.warning("configPolicy {}  " + policyRole.toString() + " from role id {} " + role);
        var policyConfig = policyRole.stream().map(PolicyRole::getPoliciesConfig).toList();
        return policyConfig.stream().map(PolicyConfiGRequestDTO::fromEntityToResponse).toList();

    }

    public List<PoliciesConfig> getPolicyRolesEntity(RoleConfig role) {
        var policyRole = policyRoleRepository.findAllByRoleConfig_Id(role.getId());
//        log.warning("configPolicy {}  " + policyRole.toString() + " from role id {} " + role);
        var policyConfig = policyRole.stream().map(PolicyRole::getPoliciesConfig).toList();
        return policyConfig;

    }

    public List<PolicyConfiGRequestDTO> getPolicyRolesList(List<RoleConfig> roles) {

        List<PolicyRole> policyRoles = policyRoleRepository.findAllByRoleConfigIn(roles);
        List<PoliciesConfig> policies = policyRoles.stream()
                .map(PolicyRole::getPoliciesConfig)
                .toList();

        return policies.stream()
                .map(PolicyConfiGRequestDTO::fromEntityToResponse)
                .toList();
    }

    private void deletePolicyRoles(RoleConfig role) {

        policyRoleRepository.deleteAllByRoleConfig(role);

    }

    private void updatePolicyRoles(Set<Long> policyIds, RoleConfig role) {

        List<PolicyRole> existingPolicyRoles = policyRoleRepository.findAllByRoleConfig(role);
        Set<Long> existingPolicyIds = existingPolicyRoles.stream()
                .map(policyRole -> policyRole.getPoliciesConfig().getId())
                .collect(Collectors.toSet());

        if (policyIds == null || policyIds.isEmpty()) {
            deletePolicyRoles(role);
            return;
        }

        if (policyIds.equals(existingPolicyIds)) {
            return;
        }


        deletePolicyRoles(role);
        createPolicyRoles(policyIds, role);
    }


    private RoleData roleDataMapper(RoleConfig roleConfig) {
        return RoleData.builder()
                .id(roleConfig.getId())
                .name(roleConfig.getName())
                .status(roleConfig.getStatus())
                .creationDate(roleConfig.getCreationDate())
                .updateDate(roleConfig.getUpdateDate())
                .description(roleConfig.getRoleDescription())
                .approvalStatus(roleConfig.getApprovalStatus())
                .build();

    }


}
