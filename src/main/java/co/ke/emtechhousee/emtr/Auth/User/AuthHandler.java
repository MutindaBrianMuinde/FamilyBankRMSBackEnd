package co.ke.emtechhousee.emtr.Auth.User;


import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.ExceptionHandling.ExceptionLogger;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.LoginUserRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User.UpdatePasswordRequest;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.AuthEntityResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.InitialLoginResponse;
import co.ke.emtechhousee.emtr.Auth.Otp.OtpService;
import co.ke.emtechhousee.emtr.Auth.User.Request.AuthRequest;
import co.ke.emtechhousee.emtr.Auth.User.Request.ConfirmForgotPasswordRequestDto;
import co.ke.emtechhousee.emtr.Auth.User.Request.OtpRequest;
import co.ke.emtechhousee.emtr.Auth.User.Request.PassweordForgotRequest;
import co.ke.emtechhousee.emtr.Auth.User.Response.OtpResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.exceptions.custom.MailServiceException;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.mail.MessagingException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.crossstore.ChangeSetPersister;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.regex.Pattern;

@Slf4j
@CrossOrigin
@RestController
@AllArgsConstructor
@RequestMapping("api/v1/authentication")
public class AuthHandler  {
    private final OtpService otpService;
    private final AuditTrailProvider audit;
    private final ExceptionLogger exceptionLogger;
    private final Pattern passwordPattern = Pattern.compile("^(?=.*\\d)(?=.*[a-z])(?=.*[A-Z])(?=.*[a-zA-Z]).{12,60}$");
    @Autowired
    UserService userService;

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginUserRequest body,HttpServletRequest httpServletRequest,HttpServletResponse httpServletResponse) {
//        try {
            InitialLoginResponse response = this.userService.authenticateUser(body.getEmail(), body.getPassword(),httpServletRequest,httpServletResponse);
            return ResponseEntity.ok().body(response);
//        } catch (Exception e) {
//            System.out.println("Error");
//            exceptionLogger.logError(e.getMessage());
//            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage());
//        }
    }

    @PostMapping("/logout-other-devices")
    public ResponseEntity<ApiResponse> logoutOtherDevices(
           @RequestParam String userEmail) {
        userService.logoutDeices(userEmail);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true,null,201,
                "Other devices revoked successfully",LocalDateTime.now().toString()));
    }
    @PostMapping("/update-password")
    public ResponseEntity<AuthEntityResponse> updatePassword(@RequestBody UpdatePasswordRequest body) {
        AuthEntityResponse response;
        if (!Objects.isNull(body.getPassword()) && passwordPattern.matcher(body.getPassword()).find()) {
            response = this.userService.updateUserPassword(body.getEmail(), body.getPreviousPassword(), body.getPassword());
        } else {
           throw new IllegalArgumentException("Password requirements: Minimum 12 characters, at least one uppercase letter, one lowercase letter, one number and one special character");
        }

        return ResponseEntity.ok().body(response);
    }

    @PostMapping("/otp")
    public ResponseEntity<?> otp(@RequestBody OtpRequest otp, HttpServletResponse httpServletResponse, HttpServletRequest httpServletRequest) {
            return ResponseEntity.ok().body(this.userService.otp(otp, httpServletResponse,httpServletRequest));

    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refreshToken(@RequestBody AuthRequest req,HttpServletResponse httpServletResponse) {
        return ResponseEntity.ok(this.userService.refreshToken(req,httpServletResponse));
    }

    @PostMapping("/resend-otp")
    public ResponseEntity<?> resendOtp(@RequestBody OtpRequest otp,HttpServletResponse httpServletResponse) {
        try {
            String newJwt = this.userService.resendOtp(otp.getEmail(),httpServletResponse);
            return ResponseEntity.ok(new OtpResponse(newJwt, "OTP sent to your email"));
        } catch (MailServiceException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new OtpResponse(null, e.getMessage()));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(@RequestBody AuthRequest req,HttpServletResponse httpServletResponse,HttpServletRequest httpServletRequest) {
        userService.logOut(req.getAccessToken(),httpServletResponse,httpServletRequest);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/validate-token")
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

    @Operation(summary = "Request for Update user password")
    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse> forgotPassword(@RequestBody PassweordForgotRequest passweordForgotRequest) throws MessagingException, ChangeSetPersister.NotFoundException {
        String pf= userService.forgotPasswordRequest(passweordForgotRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse(true,null, 201,pf, LocalDateTime.now().toString()));
    }
    @Operation(summary = "confirm user password forgot")
    @PostMapping("/confirm-forgot-password")
    public ResponseEntity<ApiResponse> confirmForgotPassword(@RequestBody ConfirmForgotPasswordRequestDto confirmForgotPasswordRequestDto){
        userService.confirmForgotPassword(confirmForgotPasswordRequestDto);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true,null,201,"Password updated successfully",LocalDateTime.now().toString()));
    }

}



