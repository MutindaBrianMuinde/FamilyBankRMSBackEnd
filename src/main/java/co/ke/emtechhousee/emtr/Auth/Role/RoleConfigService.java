package co.ke.emtechhousee.emtr.Auth.Role;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.AuthEntityResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.Role.RoleResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.Role.RolesResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Role.RoleAccessRights;
import co.ke.emtechhousee.emtr.Auth.Data.Role.RoleData;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.java.Log;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.stream.Collectors;

import static co.ke.emtechhousee.emtr.AuthenticationModule.Security.UserRequestContext.getCurrentUser;

@Service
@Log
@RequiredArgsConstructor
public class RoleConfigService {
    private final RoleConfigRepository roleConfigRepository;
    private final AuditTrailProvider audit;

    public List<RoleAccessRights> accessRights() {
        return Arrays.stream(AccessRight.values())
                .map(s -> RoleAccessRights.builder().name(s.getName()).category(s.getCategory()).subCategory(s.getSubCategory()).accessRights(s).build())
                .collect(Collectors.toList());
    }

    public AuthEntityResponse createRole(@NonNull String name, List<AccessRight> accessRights) {
        AuthEntityResponse response;

        if (roleConfigRepository.findByName(name).isPresent()) {
            throw new RuntimeException("Role with name: " + name + " already exists");
        }

        RoleConfig roleConfig = new RoleConfig();
        roleConfig.setName(name);
        roleConfig.setAccessRights(accessRights);
        roleConfig.setStatus(1);
        roleConfig = roleConfigRepository.save(roleConfig);

        response = AuthEntityResponse.builder().statusCode(HttpStatus.CREATED.value()).message("Role created successfully !").build();
        log.log(Level.INFO, "Role created successfully");
        audit.log("ROLE", AuditEventType.CREATE, AuditEventStatus.SUCCESS, null, "Creating role: ", roleConfig.getName());

        return response;
    }

    public AuthEntityResponse updateRole(@NonNull Long id, @NonNull String name, @NonNull List<AccessRight> accessRights) {
        AtomicReference<AuthEntityResponse> res = new AtomicReference<>();

        this.roleConfigRepository.findById(id).ifPresentOrElse(role -> {
            AtomicReference<RoleConfig> roleConfig = new AtomicReference<>(role);

            if (roleConfig.get().getStatus().compareTo(1) == 0) {
                roleConfig.get().setName(name);
                roleConfig.get().setAccessRights(accessRights);
                roleConfig.set(this.roleConfigRepository.save(roleConfig.get()));
                log.log(Level.INFO, "Role updated successfully");

                audit.log("USER ACCOUNTS", AuditEventType.UPDATE, AuditEventStatus.SUCCESS, Map.of("updatedBy", getCurrentUser()), "Updating role: ", roleConfig.get().getName());

                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.OK.value()).message("Role updated successfully").build());
            } else {
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("Role with the id %s is not active", id)).build());
                log.log(Level.WARNING, String.format("Role with the id %s is not active", id));
                audit.log("USER ACCOUNTS", AuditEventType.UPDATE, AuditEventStatus.FAILED, Map.of("updatingBy", getCurrentUser()), "Attempting to update an inactive role");
            }
        }, () -> {
            res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("Role with the id %s not found", id)).build());
        });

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
                log.log(Level.INFO, "Role activated successfully");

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
                log.log(Level.INFO, "Role activated successfully");
                audit.log("ROLES", AuditEventType.DEACTIVATE, AuditEventStatus.SUCCESS, Map.of("currentStatus", roleConfig.get().getStatus()), "Deactivating role: ", roleConfig.get().getName());

                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.OK.value()).message("Role deactivated successfully").build());
            } else {
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message("Selected role is already inactive").build());
                log.log(Level.WARNING, "Selected role is already inactive");
                audit.log("ROLES", AuditEventType.DEACTIVATE, AuditEventStatus.FAILED, null, "Attempting to deactivate an already inactive role");
            }
        }, () -> {
            res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("Role with the id %s not found", id)).build());
        });

        return res.get();
    }


    public RolesResponse getRoles() {
        AtomicReference<RolesResponse> rolesResponse = new AtomicReference<>();

        List<RoleConfig> roles = this.roleConfigRepository.findAll();

        List<RoleData> rolesData = new ArrayList<>();

        if (!roles.isEmpty()) {
            roles.forEach(roleConfig -> {
                RoleData roleData = RoleData.builder()
                        .id(roleConfig.getId())
                        .name(roleConfig.getName())
                        .status(roleConfig.getStatus())
                        .creationDate(roleConfig.getCreationDate())
                        .updateDate(roleConfig.getUpdateDate())
                        .build();

                List<RoleAccessRights> accessRights = new ArrayList<>();

                if (roleConfig.getAccessRights() != null && !roleConfig.getAccessRights().isEmpty()) {
                    roleConfig.getAccessRights().forEach(s -> {
                        accessRights.add(RoleAccessRights.builder().name(s.getName()).category(s.getCategory()).subCategory(s.getSubCategory()).accessRights(s).build());
                    });
                }

                roleData.setAccessRights(accessRights);

                rolesData.add(roleData);

            });

            rolesResponse.set(RolesResponse.builder().status(HttpStatus.OK.value()).message("Roles Found").roles(rolesData).build());
        }
        audit.log("ROLES", AuditEventType.READ, AuditEventStatus.SUCCESS, null, "Viewing roles");
        return rolesResponse.get();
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
                    .build();

            List<RoleAccessRights> accessRights = new ArrayList<>();

            if (roleConfig.getAccessRights() != null && !roleConfig.getAccessRights().isEmpty()) {
                roleConfig.getAccessRights().forEach(s -> {
                    accessRights.add(RoleAccessRights.builder().name(s.getName()).category(s.getCategory()).subCategory(s.getSubCategory()).accessRights(s).build());
                });
            }

            roleData.setAccessRights(accessRights);
            audit.log("ROLES", AuditEventType.READ, AuditEventStatus.SUCCESS, null, "Viewing role by id ", String.valueOf(id));
            roleResponse.set(RoleResponse.builder().status(HttpStatus.OK.value()).message("Role Found").role(roleData).build());
        }, () -> {
            audit.log("ROLES", AuditEventType.READ, AuditEventStatus.FAILED, null, "Attempting to view role with invalid id: ", String.valueOf(id));
            log.log(Level.INFO, String.format("Role with the id %s not found", id));
        });

        return roleResponse.get();
    }

    public RolesResponse getRolesByStatus(@NonNull Integer status) {
        AtomicReference<RolesResponse> rolesResponse = new AtomicReference<>();

        List<RoleConfig> roles = this.roleConfigRepository.findByStatus(status);

        List<RoleData> rolesData = new ArrayList<>();

        if (!roles.isEmpty()) {
            roles.forEach(roleConfig -> {
                RoleData roleData = RoleData.builder()
                        .id(roleConfig.getId())
                        .name(roleConfig.getName())
                        .status(roleConfig.getStatus())
                        .creationDate(roleConfig.getCreationDate())
                        .updateDate(roleConfig.getUpdateDate())
                        .build();

                List<RoleAccessRights> accessRights = new ArrayList<>();

                if (roleConfig.getAccessRights() != null && !roleConfig.getAccessRights().isEmpty()) {
                    roleConfig.getAccessRights().forEach(s -> {
                        accessRights.add(RoleAccessRights.builder().name(s.getName()).category(s.getCategory()).subCategory(s.getSubCategory()).accessRights(s).build());
                    });
                }

                roleData.setAccessRights(accessRights);

                rolesData.add(roleData);

            });
            audit.log("ROLES", AuditEventType.READ, AuditEventStatus.SUCCESS, null, "Viewing roles by status ", String.valueOf(status));
            rolesResponse.set(RolesResponse.builder().status(HttpStatus.OK.value()).message("Roles Found").roles(rolesData).build());
        } else {
            audit.log("ROLES", AuditEventType.READ, AuditEventStatus.FAILED, null, "Attempting to view roles with status: ", String.valueOf(status));
        }

        return rolesResponse.get();
    }


}
