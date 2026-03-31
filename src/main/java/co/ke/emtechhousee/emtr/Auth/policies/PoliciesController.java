package co.ke.emtechhousee.emtr.Auth.policies;

import co.ke.emtechhousee.emtr.Auth.User.Request.ApprovalConfigRequest;
import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PermissionRequestDto;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PoliciesRequestDTO;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/policies")
@RequiredArgsConstructor
@Slf4j
public class PoliciesController {
    private final PoliciesService policesService;

    @Operation(summary = "Endpoint to create a configPolicy")
    @PostMapping("/create-policy")
    public ResponseEntity<ApiResponse> createPolicy(@Valid @RequestBody PoliciesRequestDTO policiesRequestDTO) {
        policesService.createPolicy(policiesRequestDTO);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse(true, null, 201,
                "Policy created successfully", LocalDateTime.now().toString()));
    }

    @Operation(summary = "Endpoint to create permissions")
    @PostMapping("/create-permissions")
    public ResponseEntity<ApiResponse> createPermission(@Valid @RequestBody List<PermissionRequestDto> permisionRequestDto) {
        policesService.createPermissions(permisionRequestDto);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse(true, null, 201,
                "Permission created successfully", LocalDateTime.now().toString()));

    }

    @Operation(summary = "Endpoint to Update policies")
    @PutMapping("/update-policies")
    public ResponseEntity<ApiResponse> updatePolicies(@RequestBody PoliciesRequestDTO policiesRequestDTO) {
        policesService.updatePolicies(policiesRequestDTO);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse(true, null, 201,
                "Policy updated successfully", LocalDateTime.now().toString()));
    }
    @Operation(summary = "Endpoint to approve policy")
    @PostMapping("/approve-policy")
    public ResponseEntity<ApiResponse> approvePolicy(@Valid @RequestBody ApprovalConfigRequest approvalConfigRequest){
        policesService.approvePolicies(approvalConfigRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true,null,201,"Success",LocalDateTime.now().toString()));

    }
    @Operation(summary = "Endpoint to approve anything in the system")
    @PostMapping("/approve")
    public ResponseEntity<ApiResponse> approveAll(@Valid @RequestBody ApprovalConfigRequest approvalConfigRequest){
        policesService.approvePolicies(approvalConfigRequest,approvalConfigRequest.updateRecordsType());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true,null,201,"Success",LocalDateTime.now().toString()));

    }

    @Operation(summary = "Endpoint to update permissions")
    @PutMapping("/update-permission")
    public ResponseEntity<ApiResponse> updatePermission(@RequestBody PermissionRequestDto permissionRequestDto) {
        policesService.updatePermissions(permissionRequestDto);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse(true, null, 201,
                "Permission updated successfully", LocalDateTime.now().toString()));
    }

    @Operation(summary = "Endpoint to get policies")
    @GetMapping("/search-policies")
    public ResponseEntity<ApiResponse> getPolicies(@RequestParam(required = false) String policyName, @RequestParam(required = false) Long moduleId,
                                                   @RequestParam(required = false) Long permissionId, @RequestParam(required = false) PERMISSION_CATEGORY permissionCategory,
                                                   @RequestParam(required = false) Long roleId,
                                                   @RequestParam(required = false)PoliciesStatus policiesStatus,
                                                   @RequestParam(defaultValue = "50") int pageSize,
                                                   @RequestParam(defaultValue = "0") int pageNumber,
                                                   @RequestParam(required = false) String permissionSubCategory,
                                                   @RequestParam(required = false)ApprovalStatus approvalStatus
                                                   ) {
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse(true, policesService.getPolicies(policyName, moduleId, permissionId,
                permissionCategory, roleId,permissionSubCategory ,policiesStatus,approvalStatus,PageRequest.of(pageNumber, pageSize)), 200, "Policies fetched successfully", LocalDateTime.now().toString()));
    }

    @Operation(summary = "Endpoint to search permissions")
    @GetMapping("/search-permissions")
    public ResponseEntity<ApiResponse> getPermissions(@RequestParam(required = false) String permissionName, @RequestParam(required = false) PERMISSION_CATEGORY permissionCategory,
                                                      @RequestParam(defaultValue = "50") int pageSize,
                                                      @RequestParam(defaultValue = "0") int pageNumber) {
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse(true, policesService.searchPermissions(permissionName,
                permissionCategory, PageRequest.of(pageNumber, pageSize)), 200, "Permissions fetched successfully", LocalDateTime.now().toString()));

    }

    @Operation(summary = "Endpoint to get policies by Id")
    @GetMapping("/get-policy-by-id")
    public ResponseEntity<ApiResponse> getPolicyById(@RequestParam Long policyId) {
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>(true, policesService.getPolicyById(policyId), 200,
                "Policy fetched successfully", LocalDateTime.now().toString()));
    }
//@HasContextualPolicy(permission = "UPDATE_SUBSIDIARY", category = PERMISSION_CATEGORY.CONFIG)
    @Operation(summary = "Endpoint to get permissions by id")
    @GetMapping("get-permissions-by-id")
    public ResponseEntity<ApiResponse> getPermissionsById(@RequestParam Long permissionId) {
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>(true, policesService.getPermissionsById(permissionId), 200,
                "Permission fetched successfully", LocalDateTime.now().toString()));
    }
    @Operation(summary = "Delete policies by configPolicy id and all the join tables associated")
    @DeleteMapping("/delete-by-policyId")
    public ResponseEntity<ApiResponse> deletePoliciesByPolicyId(@RequestParam Long id) {
        policesService.deletePolicies(id);
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse(true, null, 201,
                "Policy deleted successfully", LocalDateTime.now().toString()));
    }

    @GetMapping("/get-role-details")
    public ResponseEntity<ApiResponse> getRoleDetails(@RequestParam Long roleId) {
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse(true,policesService.getRoleDetailsByRoleId(roleId),200,
                "Role details fetched successfully",LocalDateTime.now().toString()));
    }
    @Operation(summary = "Endpoint to get all modules associated by a particular policy Id")
    @GetMapping("/search-modules-by-policyId")
    public ResponseEntity<ApiResponse> getModulesByPolicyId(@RequestParam Long policyId) {
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse(true,policesService.getModulesByPolicyId(policyId),
                200,"Modules fetched successfully",LocalDateTime.now().toString()));
    }


    @Operation(summary = "get policies status count")
    @GetMapping("/get-polies-status-count")
    public ResponseEntity<ApiResponse> getPoliciesStatusCount() {
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>(true,
                policesService.getPolicyStatusAnalytics(),200,"Policy analytics fetched successfully",LocalDateTime.now().toString()));
    }

}
