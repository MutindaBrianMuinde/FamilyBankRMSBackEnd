package co.ke.emtechhousee.emtr.Auth.Role;


import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.Role.CreateRoleConfigRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.Role.UpdateRoleConfigRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.Role.UpdateRoleConfigStatusRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.AuthEntityResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.Role.RoleResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.Role.RolesResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Role.RoleAccessRights;
import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@CrossOrigin
@RestController
@RequestMapping(path = "/api/v1/roles")
public class RoleConfigHandler {
    private static final Logger log = LoggerFactory.getLogger(RoleConfigHandler.class);
    @Autowired
    private RoleConfigService roleConfigService;

    @GetMapping("/access-rights")
    public List<RoleAccessRights> fetchAccessRights() {
        return this.roleConfigService.accessRights();
    }

    @PostMapping("/create-role")
    public ResponseEntity<AuthEntityResponse> createRole(@RequestBody CreateRoleConfigRequest createRoleConfigRequest) {
        try {
            return ResponseEntity.ok().body(this.roleConfigService.createRole(createRoleConfigRequest.getRoleName(), createRoleConfigRequest.getPolicyIds(), createRoleConfigRequest.getRoleDescription()));
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.NOT_ACCEPTABLE).body(new AuthEntityResponse(406, ex.getMessage()));
        }
    }

    @PutMapping("/update-role")
    public ResponseEntity<AuthEntityResponse> updateRole(@RequestBody UpdateRoleConfigRequest body) {
        log.warn("Update Role Request {}", body);
        return ResponseEntity.ok().body(this.roleConfigService.updateRole(body.getId(), body.getRoleName(), body.getPolicyIds(), body.getRoleDescription()));
    }

    @PutMapping("/deactivate-role")
    public ResponseEntity<AuthEntityResponse> deactivateRole(@RequestBody UpdateRoleConfigStatusRequest body) {
        return ResponseEntity.ok().body(this.roleConfigService.deactivateRole(body.getId()));
    }

    @PutMapping("/activate-role")
    public ResponseEntity<AuthEntityResponse> activateRole(@RequestBody UpdateRoleConfigStatusRequest body) {
        return ResponseEntity.ok().body(this.roleConfigService.activateRole(body.getId()));
    }

    @GetMapping("/all-roles")
    public ResponseEntity<RolesResponse> fetchAllRoles(@RequestParam(required = false) ApprovalStatus approvalStatus,
                                                       @RequestParam(required = false) Integer status,
                                                       @RequestParam(required = false) String searchTerm,
                                                       @RequestParam(defaultValue = "0") int pageNumber,
                                                       @RequestParam(defaultValue = "10") int pageSize) {
        return ResponseEntity.ok().body(this.roleConfigService.getRolesPaginated(approvalStatus, status, searchTerm, PageRequest.of(pageNumber, pageSize)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<RoleResponse> fetchRoleById(@PathVariable Long id) {
        return ResponseEntity.ok().body(this.roleConfigService.getRolesById(id));
    }

    @GetMapping("/active-roles")
    public ResponseEntity<RolesResponse> fetchActiveRoles(@RequestParam(defaultValue = "0") int pageNumber,
                                                          @RequestParam(defaultValue = "10") int pageSize) {
        return ResponseEntity.ok().body(this.roleConfigService.getRolesByStatus(1, PageRequest.of(pageNumber, pageSize)));
    }

    @GetMapping("/inactive-roles")
    public ResponseEntity<RolesResponse> fetchInactiveRoles(@RequestParam(defaultValue = "0") int pageNumber,
                                                            @RequestParam(defaultValue = "10") int pageSize) {
        return ResponseEntity.ok().body(this.roleConfigService.getRolesByStatus(0, PageRequest.of(pageNumber, pageSize)));
    }

}
