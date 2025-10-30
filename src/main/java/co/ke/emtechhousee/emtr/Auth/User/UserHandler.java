package co.ke.emtechhousee.emtr.Auth.User;

import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.AdminUpdateUserPasswordRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.UpdateUserRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.UpdateUserRoleRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.UserCreateRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.AuthEntityResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.UserResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.UsersResponse;
import co.ke.emtechhousee.emtr.Auth.User.Response.OtpResponse;
import co.ke.emtechhousee.emtr.CustomerExceptions.MailServiceException;
import co.ke.emtechhousee.emtr.CustomerExceptions.MakerCheckerFailException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Repository;
import org.springframework.web.bind.annotation.*;

@Slf4j
@CrossOrigin
@RestController
@RequestMapping("users")
public class UserHandler {
    @Autowired
    UserService userService;
    @Autowired
    private UserRepository userRepository;

    @PostMapping("/create-user")
    public ResponseEntity<AuthEntityResponse> createUser(@RequestBody UserCreateRequest body) {
        AuthEntityResponse response = new AuthEntityResponse();
        String[] splitEmail = body.getEmail().split("@");

//        response = this.userService.createUser(body.getEmail(), body.getFirstName(), body.getLastName(), body.getRole());
        if (splitEmail.length == 2 && (splitEmail[1].trim().contains("equitybank.co") || splitEmail[1].trim().contains("equitybcdc"))){
             response = this.userService.createUser(body.getEmail(), body.getFirstName(), body.getLastName(), body.getRole());
        }else{
            response.setStatusCode(403);
            response.setMessage("Invalid Email Address");
        }

        return ResponseEntity.ok().body(response);
    }

    @PostMapping("/accept-terms")
    public ResponseEntity<OtpResponse> acceptTerms() {
        System.out.println("Here");
        try {
            userService.acceptTerms();
            return ResponseEntity.ok(new OtpResponse(null, "success"));
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new OtpResponse(null,
                    ex.getMessage()));
        }
    }

    @PutMapping("/update-user/{id}")
    public ResponseEntity<AuthEntityResponse> updateUser(@PathVariable Long id, @RequestBody UpdateUserRequest body) {
        AuthEntityResponse response = this.userService.updateUser(id, body.getFirstName(), body.getLastName());

        return ResponseEntity.ok().body(response);
    }

    @PutMapping("/update-user-role")
    public ResponseEntity<?> updateUserRole(@RequestBody UpdateUserRoleRequest body) {
        try {
            AuthEntityResponse response = this.userService.updateUserRole(body.getEmail(), body.getRoleId());
            return ResponseEntity.ok().body(response);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new OtpResponse(null, e.getMessage()));
        }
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
    public ResponseEntity<UsersResponse> getAllAccounts() {
        UsersResponse users = this.userService.getAllUsers();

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
    public ResponseEntity<UsersResponse> fetchAllActiveUserAccounts() {
        UsersResponse users = this.userService.getUsersByStatus("Active");

        if (users != null) {
            return ResponseEntity.ok().body(users);
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/locked-accounts")
    public ResponseEntity<UsersResponse> fetchAllLockedUserAccounts() {
        UsersResponse users = this.userService.getUsersByStatus("Locked");

        if (users != null) {
            return ResponseEntity.ok().body(users);
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody AdminUpdateUserPasswordRequest adminUpdateUserPasswordRequest) {
        try {
            if (this.userService.adminResetPassword(adminUpdateUserPasswordRequest.getEmail())) {
                return ResponseEntity.ok().body(new AuthEntityResponse(200, "User password reset successfully"));
            } else {
                return ResponseEntity.ok().body(new AuthEntityResponse(400, "User password failed to rest."));
            }
        } catch (MakerCheckerFailException ignored) {
            return ResponseEntity.status(403).body(new OtpResponse(null, "You cannot reset your own account password"));
        } catch (MailServiceException e) {
            return ResponseEntity.status(403).body(new OtpResponse(null, e.getMessage()));
        }

    }

    @PostMapping("/admin-kick-out")
    public ResponseEntity<?> adminKickOut(@RequestBody String email) {
        try {
            this.userService.adminKickOut(email);
            return ResponseEntity.status(200).body(new OtpResponse(null, "User kicked out"));
        } catch (Exception e) {
            return ResponseEntity.status(403).body(new OtpResponse(null, e.getMessage()));
        }
    }

    @GetMapping("/deleted-accounts")
    public ResponseEntity<UsersResponse> fetchAllDeletedUserAccounts() {
        UsersResponse users = this.userService.getUsersByStatus("Deleted");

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
}
