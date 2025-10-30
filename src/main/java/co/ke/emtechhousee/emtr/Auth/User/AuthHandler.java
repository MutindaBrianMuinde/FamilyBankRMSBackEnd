package co.ke.emtechhousee.emtr.Auth.User;


import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.ExceptionHandling.ExceptionLogger;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.LoginUserRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.UpdatePasswordRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.AuthEntityResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.InitialLoginResponse;
import co.ke.emtechhousee.emtr.Auth.Otp.OtpService;
import co.ke.emtechhousee.emtr.Auth.User.Request.AuthRequest;
import co.ke.emtechhousee.emtr.Auth.User.Request.OtpRequest;
import co.ke.emtechhousee.emtr.Auth.User.Response.OtpResponse;
import co.ke.emtechhousee.emtr.Auth.exceptions.TokenValidationException;
import co.ke.emtechhousee.emtr.AuthenticationModule.Security.JwtUtils;
import co.ke.emtechhousee.emtr.CustomerExceptions.MailServiceException;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Objects;
import java.util.regex.Pattern;

@Slf4j
@CrossOrigin
@RestController
@AllArgsConstructor
@RequestMapping("api/v1/authentication")
public class AuthHandler {
    @Autowired
    UserService userService;
    private final OtpService otpService;
    private final AuditTrailProvider audit;
    private final ExceptionLogger exceptionLogger;
    private final JwtUtils jwtUtils;
    private final Pattern passwordPattern = Pattern.compile("^(?=.*\\d)(?=.*[a-z])(?=.*[A-Z])(?=.*[a-zA-Z]).{12,60}$");

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginUserRequest body) {
        try {
            InitialLoginResponse response = this.userService.authenticateUser(body.getEmail(), body.getPassword());
            return ResponseEntity.ok().body(response);
        }catch (Exception e){
            System.out.println("Error");
            exceptionLogger.logError(e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage());
        }
    }

    @PostMapping("/update-password")
    public ResponseEntity<AuthEntityResponse> updatePassword(@RequestBody UpdatePasswordRequest body) {
        AuthEntityResponse response;
        if (!Objects.isNull(body.getPassword()) && passwordPattern.matcher(body.getPassword()).find()) {
            response = this.userService.updateUserPassword(body.getEmail(), body.getPreviousPassword(), body.getPassword());
        } else {
            response = new AuthEntityResponse();
            response.setMessage("Password requirements: Minimum 12 characters, at least one uppercase letter, one lowercase letter, one number and one special character");
            response.setStatusCode(403);
        }

        return ResponseEntity.ok().body(response);
    }

    @PostMapping("otp")
    public ResponseEntity<?> otp(@RequestBody OtpRequest otp) {
        try {
             return ResponseEntity.ok().body(this.userService.otp(otp));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new OtpResponse(null, e.getMessage()));
        }
    }

    @PostMapping("refresh")
    public ResponseEntity<?> refreshToken(@RequestBody AuthRequest req) {
        log.info("refresh req {}", req.getRefreshToken());
        try {
             return ResponseEntity.ok(this.userService.refreshToken(req.getRefreshToken()));
        } catch (TokenValidationException e) {
            throw e;
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new OtpResponse(null, "Error encountered, expired session. please logout and login again to continue"));
        }
    }

    @PostMapping("resend-otp")
    public ResponseEntity<?> resendOtp(@RequestBody OtpRequest otp) {
        try {
            String newJwt = this.userService.resendOtp(otp.getEmail());
            return ResponseEntity.ok(new OtpResponse(newJwt, null));
        } catch (MailServiceException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new OtpResponse(null, e.getMessage()));
        }
    }

    @PostMapping("logout")
    public ResponseEntity<?> logout(@RequestBody AuthRequest req) {
        userService.logOut(req.getAccessToken());
        return ResponseEntity.ok().build();
    }

    @GetMapping("validate-token")
    public ResponseEntity<Boolean> validateToken(@RequestHeader("Authorization") String authHeader) {
        try {
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                return ResponseEntity.ok(false);
            }

            String token = authHeader.substring(7);
            return ResponseEntity.ok(otpService.validateJwtToken(token, "Access"));
        } catch (Exception e) {
            log.error("Error when checking token validity: {}", e.getMessage(), e);
            return ResponseEntity.ok(false);
        }
    }

}



