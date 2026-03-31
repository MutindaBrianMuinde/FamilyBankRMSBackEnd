package co.ke.emtechhousee.emtr.Auth.User;

import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.AdminUpdateUserPasswordRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.UpdateUserRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.UpdateUserRoleRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.UserCreateRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.AuthEntityResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.UserResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.UsersResponse;
import co.ke.emtechhousee.emtr.Auth.User.Request.ApprovalConfigRequest;
import co.ke.emtechhousee.emtr.Auth.User.Request.ConfirmForgotPasswordRequestDto;
import co.ke.emtechhousee.emtr.Auth.User.Request.PassweordForgotRequest;
import co.ke.emtechhousee.emtr.Auth.User.Response.OtpResponse;
import co.ke.emtechhousee.emtr.Auth.User.drafts.UpdateRecordsType;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.mail.MessagingException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.crossstore.ChangeSetPersister;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

@Slf4j
@CrossOrigin
@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class UserHandler {

    private final UserService userService;

    private final UserRepository userRepository;

    @PostMapping("/create-user")
    public ResponseEntity<AuthEntityResponse> createUser(@RequestBody UserCreateRequest body) {
        new AuthEntityResponse();
        AuthEntityResponse response;
        response = this.userService.createUser(body.getEmail(), body.getFirstName(), body.getLastName(), body.getRole());
        return ResponseEntity.ok().body(response);
    }

    @Operation(summary = "End point to approve user maker checker")
    @PostMapping("/approve-user")
    public ResponseEntity<ApiResponse> approverUser(@RequestBody ApprovalConfigRequest approvalConfigRequest) {
        userService.approveUser(approvalConfigRequest, UpdateRecordsType.USER);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true, null,
                201, "Success", LocalDateTime.now().toString()));
    }

    @PostMapping("/accept-terms")
    public ResponseEntity<OtpResponse> acceptTerms() {
        userService.acceptTerms();
        return ResponseEntity.ok(new OtpResponse(null, "success"));
    }

    @PutMapping("/update-user/{id}")
    public ResponseEntity<ApiResponse> updateUser(@PathVariable Long id, @RequestBody UpdateUserRequest body) {
        String  response = this.userService.updateUserMaker(id, body.getFirstName(), body.getLastName(), body.getRoleId());
        return ResponseEntity.ok().body(new ApiResponse<>(true,null,201,"Success",LocalDateTime.now().toString()));
    }

    @PutMapping("/update-user-role")
    public ResponseEntity<ApiResponse> makeupdateUserRole(@RequestBody UpdateUserRoleRequest body) {
        this.userService.makeUpdateUserRole(body.getRoleId(),body.getEmail(), body.getRoleId());
        return ResponseEntity.ok().body(new ApiResponse<>(true,null,201,"Success",LocalDateTime.now().toString()));
    }
    @PutMapping("/approve-user-role")
    public ResponseEntity<ApiResponse> approveUpdateUserRole(@RequestBody ApprovalConfigRequest approvalConfigRequest) {
        this.userService.updateUserRole(approvalConfigRequest);
        return ResponseEntity.ok().body(new ApiResponse<>(true,null,201,"Success",LocalDateTime.now().toString()));
    }

    @PutMapping("/lock-user/{email}")
    public ResponseEntity<AuthEntityResponse> lockUser(@PathVariable String email) {
        AuthEntityResponse response = this.userService.updateUserStatus(email, "Locked");
        return ResponseEntity.ok().body(response);
    }

    @PutMapping("/unlock-user-account/{email}")
    public ResponseEntity<AuthEntityResponse> unlockUser(@PathVariable String email) {
        AuthEntityResponse response = this.userService.updateUserStatus(email, "Active");
        return ResponseEntity.ok().body(response);
    }

    @PutMapping("/delete-user/{email}")
    public ResponseEntity<AuthEntityResponse> deleteUser(@PathVariable String email) {
        AuthEntityResponse response = this.userService.updateUserStatus(email, "Deleted");
        return ResponseEntity.ok().body(response);
    }

    @PutMapping("/restore-user/{email}")
    public ResponseEntity<AuthEntityResponse> restoreUser(@PathVariable String email) {
        AuthEntityResponse response = this.userService.updateUserStatus(email, "Active");
        return ResponseEntity.ok().body(response);
    }

    @GetMapping("/all-accounts")
    public ResponseEntity<UsersResponse> getAllAccounts(@RequestParam(defaultValue = "50") int pageSize, @RequestParam(defaultValue = "0") int pageNumber) {
        UsersResponse users = this.userService.getAllUsers(PageRequest.of(pageNumber, pageSize));

        if (users != null) {
            return ResponseEntity.ok().body(users);
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/{email}")
    public ResponseEntity<UserResponse> getUserDetails(@PathVariable String email) {
        UserResponse user = this.userService.getUserDetails(email);

        if (user != null) {
            return ResponseEntity.ok().body(user);
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/active-accounts")
    public ResponseEntity<UsersResponse> fetchAllActiveUserAccounts(@RequestParam(defaultValue = "50") int pageSize, @RequestParam(defaultValue = "0") int pageNumber) {
        UsersResponse users = this.userService.getUsersByStatus("Active", PageRequest.of(pageNumber, pageSize));

        if (users != null) {
            return ResponseEntity.ok().body(users);
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/locked-accounts")
    public ResponseEntity<UsersResponse> fetchAllLockedUserAccounts(@RequestParam(defaultValue = "50") int pageSize, @RequestParam(defaultValue = "0") int pageNumber) {
        UsersResponse users = this.userService.getUsersByStatus("Locked", PageRequest.of(pageNumber, pageSize));

        if (users != null) {
            return ResponseEntity.ok().body(users);
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody AdminUpdateUserPasswordRequest adminUpdateUserPasswordRequest) {
        this.userService.adminResetPassword(adminUpdateUserPasswordRequest.getEmail());
        return ResponseEntity.ok().body(new AuthEntityResponse(200, "User password reset successfully"));
    }

    @PostMapping("/admin-kick-out")
    public ResponseEntity<?> adminKickOut(@RequestBody String email) {
        this.userService.adminKickOut(email);
        return ResponseEntity.status(200).body(new OtpResponse(null, "User kicked out"));
    }

    @GetMapping("/deleted-accounts")
    public ResponseEntity<UsersResponse> fetchAllDeletedUserAccounts(@RequestParam(defaultValue = "50") int pageSize, @RequestParam(defaultValue = "0") int pageNumber) {
        UsersResponse users = this.userService.getUsersByStatus("Deleted", PageRequest.of(pageNumber, pageSize));

        if (users != null) {
            return ResponseEntity.ok().body(users);
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/analytics")
    public ResponseEntity<?> getAnalytics() {
        Object analytics = userRepository.getAnalytics();
        return ResponseEntity.ok().body(analytics);
    }

    @GetMapping("/get-user-by-id")
    public ResponseEntity<ApiResponse> getUserById(@RequestParam Long id) {
        return ResponseEntity.ok().body(new co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse<>(true, userService.getUserById(id), 200, "Success", LocalDateTime.now().toString()));
    }


}
