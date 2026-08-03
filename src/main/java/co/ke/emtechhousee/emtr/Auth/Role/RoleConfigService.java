package co.ke.emtechhousee.emtr.Auth.Role;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.AuthEntityResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.Role.RoleResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.Role.RolesResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Role.RoleAccessRights;
import co.ke.emtechhousee.emtr.Auth.Data.Role.RoleData;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.CountService;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.enums.CountEntityType;
import co.ke.emtechhousee.emtr.Auth.Role.enums.AccessRight;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.responses.CountResponse;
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

import static co.ke.emtechhousee.emtr.Auth.AuthenticationModule.Security.UserRequestContext.getCurrentUser;

@Service
@RequiredArgsConstructor
@Slf4j
public class RoleConfigService {
    private final RoleConfigRepository roleConfigRepository;
    private final AuditTrailProvider audit;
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
            throw new RuntimeException("Role with name: " + name + " already exists");
        }

        RoleConfig roleConfig = new RoleConfig();
        roleConfig.setName(name);
//        roleConfig.setAccessRights(accessRights);
        roleConfig.setRoleDescription(description);
        roleConfig.setStatus(1);
        roleConfig.setApprovalStatus(ApprovalStatus.APPROVED);
        roleConfig = roleConfigRepository.save(roleConfig);

        createPolicyRoles(policyIds, roleConfig);
        response = AuthEntityResponse.builder().statusCode(HttpStatus.CREATED.value()).message("Role created successfully !").build();
        log.info("Role created successfully");
        audit.log("ROLE", AuditEventType.CREATE, AuditEventStatus.SUCCESS, null, "Creating role: ", roleConfig.getName());
        countService.calculateCounts(roleConfigRepository.getRoleCounts(), CountEntityType.ROLE);
        return response;
    }

    public AuthEntityResponse createRole(@NonNull String name, Set<Long> policyIds, String description) {
        AuthEntityResponse response;

        if (roleConfigRepository.findByName(name).isPresent()) {
            throw new RuntimeException("Role with name: " + name + " already exists");
        }

        RoleConfig roleConfig = new RoleConfig();
        roleConfig.setName(name);
//        roleConfig.setAccessRights(accessRights);
        roleConfig.setRoleDescription(description);
        roleConfig.setStatus(0);
        roleConfig.setApprovalStatus(ApprovalStatus.PENDING_ONBOARDING_APPROVAL);
        roleConfig = roleConfigRepository.save(roleConfig);

        createPolicyRoles(policyIds, roleConfig);
        response = AuthEntityResponse.builder().statusCode(HttpStatus.CREATED.value()).message("Role created successfully !").build();
        log.info("Role created successfully");
        audit.log("ROLE", AuditEventType.CREATE, AuditEventStatus.SUCCESS, null, "Creating role: ", roleConfig.getName());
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
        var roleEntity=roleConfigRepository.findById(id);
       roleEntity.ifPresentOrElse(role -> {
            AtomicReference<RoleConfig> roleConfig = new AtomicReference<>(role);

            if (roleConfig.get().getStatus().compareTo(1) == 0) {
                roleConfig.get().setName(name);
                roleConfig.get().setRoleDescription(description);
//                roleConfig.get().setAccessRights(accessRights);

                roleConfig.set(this.roleConfigRepository.save(roleConfig.get()));
                log.info("Role updated successfully");
                roleConfig.get().setApprovalStatus(ApprovalStatus.PENDING_UPDATE_APPROVAL);
                draftsService.createDraft(id, UpdateRecordsType.ROLE, roleConfig.get());
//                roleConfig.set(this.roleConfigRepository.save(roleConfig.get()));
                log.info("Role updated successfully");

                audit.log("USER ACCOUNTS", AuditEventType.UPDATE, AuditEventStatus.SUCCESS, Map.of("updatedBy", getCurrentUser()), "Updating role: ", roleConfig.get().getName());
                updatePolicyRoles(policyIds, role);
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.OK.value()).message("Role updated successfully").build());
            } else {
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("Role with the id %s is not active", id)).build());
                log.warn("Role with the id {} is not active", id);
                audit.log("USER ACCOUNTS", AuditEventType.UPDATE, AuditEventStatus.FAILED, Map.of("updatingBy", getCurrentUser()), "Attempting to update an inactive role");
            }
        }, () -> {
            res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("Role with the id %s not found", id)).build());
        });
        countService.calculateCounts(roleConfigRepository.getRoleCounts(), CountEntityType.ROLE);
//        CheckerRequest req = new CheckerRequest();
//        req.setChannel(NotificationChannel.BOTH);
//        req.setPermissionName("APPROVE_ROLE");
//        req.setEntityId(roleEntity.getId().toString());
//        req.setEntityType(EntityType.ROLE);
//        req.setInitiatedBy(roleConfig.getMaker());
//
//        req.setMakerName(roleConfig.getMaker());
//        req.setActionType(ActionTypes.APPROVE_ROLE.toString());
//        req.setEntityName(roleConfig.getName());
//        req.setDescription("Role Onboarding approval for " + roleConfig.getName());
//        req.setSubmittedAt(LocalDateTime.now().toString());
//        req.setAppLink("/admin/roles/view/" + roleConfig.getId());
//        notificationService.notifyChecker(req);
        return res.get();
    }

    public AuthEntityResponse activateRole(@NonNull Long id) {
        AtomicReference<AuthEntityResponse> res = new AtomicReference<>();

        this.roleConfigRepository.findById(id).ifPresentOrElse(role -> {
            AtomicReference<RoleConfig> roleConfig = new AtomicReference<>(role);

            if (roleConfig.get().getStatus().compareTo(1) != 0) {
                Integer initialStatus = roleConfig.get().getStatus();
                roleConfig.get().setStatus(1);
                roleConfig.set(this.roleConfigRepository.save(roleConfig.get()));

                Map<String, Object> changes = Map.of(
                        "status", Map.of("from", initialStatus, "to", roleConfig.get().getStatus())
                );

                audit.log("ROLES", AuditEventType.ACTIVATE, AuditEventStatus.SUCCESS, changes, "Activating an inactive role: ", roleConfig.get().getName());
                log.info("Role activated successfully");

                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.OK.value()).message("Role activated successfully").build());
            } else {
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message("Selected role is active").build());
                audit.log("ROLES", AuditEventType.UPDATE, AuditEventStatus.FAILED, Map.of("currentStatus", roleConfig.get().getStatus()), "Attempting to reactivate an active role");
            }
        }, () -> {
            res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("Role with the id %s not found", id)).build());
        });

        return res.get();
    }

    public AuthEntityResponse deactivateRole(@NonNull Long id) {
        AtomicReference<AuthEntityResponse> res = new AtomicReference<>();

        this.roleConfigRepository.findById(id).ifPresentOrElse(role -> {
            AtomicReference<RoleConfig> roleConfig = new AtomicReference<>(role);

            if (roleConfig.get().getStatus().compareTo(1) == 0) {
                roleConfig.get().setStatus(0);
                roleConfig.set(this.roleConfigRepository.save(roleConfig.get()));
                log.info("Role activated successfully");
                audit.log("ROLES", AuditEventType.DEACTIVATE, AuditEventStatus.SUCCESS, Map.of("currentStatus", roleConfig.get().getStatus()), "Deactivating role: ", roleConfig.get().getName());

                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.OK.value()).message("Role deactivated successfully").build());
            } else {
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message("Selected role is already inactive").build());
                log.warn("Selected role is already inactive");
                audit.log("ROLES", AuditEventType.DEACTIVATE, AuditEventStatus.FAILED, null, "Attempting to deactivate an already inactive role");
            }
        }, () -> {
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

        audit.log("ROLES", AuditEventType.READ, AuditEventStatus.SUCCESS, null, "Viewing roles");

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

//            if (roleConfig.() != null && !roleConfig.getAccessRights().isEmpty()) {
//                roleConfig.getAccessRights().forEach(s -> {
//                    accessRights.add(RoleAccessRights.builder().name(s.getName()).category(s.getCategory()).subCategory(s.getSubCategory()).accessRights(s).build());
//                });
            policies = getPolicyRoles(roleConfig);
//            }

            roleData.setPolicyDetails(policies);
            audit.log("ROLES", AuditEventType.READ, AuditEventStatus.SUCCESS, null, "Viewing role by id ", String.valueOf(id));
            roleResponse.set(RoleResponse.builder().status(HttpStatus.OK.value()).message("Role Found").role(roleData).build());
        }, () -> {
            audit.log("ROLES", AuditEventType.READ, AuditEventStatus.FAILED, null, "Attempting to view role with invalid id: ", String.valueOf(id));
            log.warn("Role with the id {} not found", id);
        });

        return roleResponse.get();
    }

    public RolesResponse getRolesByStatus(@NonNull Integer status, Pageable pageable) {

        Page<RoleData> rolesData = this.roleConfigRepository.findByStatus(status, pageable)
//                .stream()
                .map(this::roleDataMapper);
//                .collect(Collectors.toList());

        if (rolesData.isEmpty()) {
            audit.log("ROLES", AuditEventType.READ, AuditEventStatus.FAILED, null,
                    "Attempting to view roles with status: ", String.valueOf(status));
            return RolesResponse.builder()
                    .status(HttpStatus.NOT_FOUND.value())
                    .message("No Roles Found")
                    .build();
        }

        audit.log("ROLES", AuditEventType.READ, AuditEventStatus.SUCCESS, null,
                "Viewing roles by status ", String.valueOf(status));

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
