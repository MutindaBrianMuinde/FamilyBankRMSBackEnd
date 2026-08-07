package co.ke.emtechhousee.emtr.Auth.User;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import co.ke.emtechhousee.emtr.Audit.service.AuditEventService;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.Security.JwtUtils;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.AuthEntityResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.InitialLoginResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.LoginResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.UserResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.UsersResponse;
import co.ke.emtechhousee.emtr.Auth.Data.User.LoginData;
import co.ke.emtechhousee.emtr.Auth.Data.User.UserData;
import co.ke.emtechhousee.emtr.Auth.Data.User.UserRoleData;
import co.ke.emtechhousee.emtr.Auth.Otp.OtpService;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigRepository;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigService;
import co.ke.emtechhousee.emtr.Auth.User.Request.*;
import co.ke.emtechhousee.emtr.Auth.User.Response.AuthResponse;
import co.ke.emtechhousee.emtr.Auth.UserPasswords.UserPassword;
import co.ke.emtechhousee.emtr.Auth.Utilities.PasswordGenerator;
import co.ke.emtechhousee.emtr.Auth.Utilities.PasswordUtil;
import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Auth.exceptions.ForbiddenOperationException;
import co.ke.emtechhousee.emtr.Auth.exceptions.TermsNotAcceptedException;
import co.ke.emtechhousee.emtr.Auth.exceptions.TokenValidationException;
import co.ke.emtechhousee.emtr.Auth.exceptions.UserNotFoundException;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PolicyConfiGRequestDTO;
import co.ke.emtechhousee.emtr.MailComponent.MailService;
import co.ke.emtechhousee.emtr.baseclass.BaseConfig;
import co.ke.emtechhousee.emtr.exceptions.custom.*;
import co.ke.emtechhousee.emtr.globaldraft.DraftsRepository;
import co.ke.emtechhousee.emtr.globaldraft.DraftsService;
import co.ke.emtechhousee.emtr.globaldraft.UpdateRecordsType;
import co.ke.emtechhousee.emtr.notificationengine.NotificationService;
import co.ke.emtechhousee.emtr.notificationengine.enums.ActionTypes;
import co.ke.emtechhousee.emtr.notificationengine.enums.EntityType;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationChannel;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import co.ke.emtechhousee.emtr.notificationengine.requests.CheckerRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.MessagingException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.transaction.Transactional;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.data.crossstore.ChangeSetPersister;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

@Service
@Slf4j
@RequiredArgsConstructor
public class UserService extends BaseConfig {
    private final UserRepository userRepository;
    private final RoleConfigRepository roleConfigRepository;
    private final PasswordUtil passwordUtil;
    private final JwtUtils jwtUtils;
    private final PasswordGenerator passwordGenerator = new PasswordGenerator();
    private final OtpService otpService;
    private final AuditEventService auditEvent;
    private final MailService mailService;
    private final RoleConfigService roleConfigService;
    private final DraftsRepository draftsRepository;
    private final DraftsService draftsService;
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;
    @Value("${production}")
    private boolean production;
    @Value("${jwt.otpExpiryInSeconds}")
    private Integer otpExpiryTime;
    @Value("${jwt.jwtExpirationMinutes}")
    private Integer jwtExpiryInMinutes;
    @Value("${jwt.refreshTokenDays}")
    private Integer refreshTokenExpiryInDays;
    @Value("${application_link}")
    private String applicationLink;
    @Value("${jwt.jwtExpirationMinutes}")
    private int jwtExpirationMs;

    public RoleConfig validateUser(@NonNull String email) {

        return this.userRepository.findByEmail(email.trim())
                .filter(user -> Objects.equals(user.getStatus(), "Active"))
                .map(user -> this.userRoles(user, true))
                .orElse(null);
    }

    public Optional<User> getLoggedInUser(String email) {
        return this.userRepository.findByEmail(email);
    }

    public RoleConfig userRoles(@org.springframework.lang.NonNull User user, boolean activeOnly) {
        return userRepository.findByEmail(user.getEmail()).orElseThrow(() -> new ResourceNotFoundException("User not found")).getRoleConfig();
    }


    public InitialLoginResponse authenticateUser(@NonNull String email, @NonNull String password, HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse) {

        User user = userRepository.findByEmail(email.trim())
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_LOGIN", String.format("Failed to authenticate user %s. User with the email doesnt exist", email), "Authentication", "auth_failed_401",
                            "", null);
                    return new ResourceNotFoundException("Incorrect username or password");
                });
        // Check account status

        if (!Objects.equals(user.getStatus(), "Active") && !Objects.equals(user.getStatus(), "PASWORD_RESET")) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_LOGIN", String.format("Failed to authenticate user %s. Login attempt on an inactive account", email), "Authentication", "auth_failed_401",
                    "", null);
            throw new IllegalArgumentException("Account is inactive. Please contact your system admin.");
        }

        // Check login retries
        if (!otpService.validateLoginRetries(email)) {
            updateUserStatus(email, "Locked");

            Map<String, Object> meta = new HashMap<>();
            meta.put("reason", "MAX_RETRIES_EXCEEDED");
            meta.put("retryCount", otpService.getRetryCount(email).getRetries());
            meta.put("lockedAt", otpService.getRetryCount(email).getTimestamp().toString());
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.CRITICAL, AuditStatus.BLOCKED, "USER_LOGIN", String.format("Failed to authenticate user %s. Exceeded maximum login retries; account locked", email), "Authentication", "auth_failed_401",
                    "", meta);
            throw new IllegalArgumentException("Maximum login retries have been reached. Your account has been locked. Contact your system admin.");
        }

        Calendar lastLogin = Calendar.getInstance();
        lastLogin.setTime(user.getLastLogin());
        lastLogin.add(Calendar.MINUTE, 10);
        var userDeviceIdsList = user.getDeviceId().stream().map(DeviceIdList::deviceId).toList();


        List<UserPassword> storedPass = user.getPasswords();
        if (storedPass == null || storedPass.isEmpty()) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_LOGIN", String.format("Failed to authenticate user %s. Login password not found", email), "Authentication", "auth_failed_404",
                    "", null);
            throw new ResourceNotFoundException("No password found. Please reset your password first.");
        }

        if (!passwordUtil.matches(password.trim(), storedPass.getLast().getPassword())) {
            Map<String, Object> meta = new HashMap<>();
            meta.put("failureReason", "INVALID_PASSWORD");
            meta.put("retryCount", otpService.getRetryCount(email).getRetries());
            meta.put("maxRetries", "5");
            meta.put("lastRetryAt", otpService.getRetryCount(email).getTimestamp());
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_LOGIN", String.format("Failed to authenticate user %s. Invalid credentials provided", email), "Authentication", "auth_failed_401",
                    "", meta);
            throw new ResourceNotFoundException("Incorrect username or password");
        }

        logoutOtherDevices(email);

        if (user.getIsLoggedIn() == 1
//                && lastLogin.after(Calendar.getInstance())

            && userDeviceIdsList.stream().noneMatch(id -> id.equals(jwtUtils.getValueFromCookie(httpServletRequest, "deviceId")))
        ) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_LOGIN", String.format("Failed to authenticate user %s. Cannot authenticate multiple login sessions", email), "Authentication", "auth_session_401",
                    "", null);
            throw new IllegalArgumentException("User cannot login to have more than one active session.");
        }


//        // Check deactivated no-reply account
//        if (user.getEmail().equalsIgnoreCase("no-reply@equitybank.co.ke") && user.getFirstLogin() == 0) {
//            throw new IllegalArgumentException("Account is deactivated.");
//        }

        UserData userData = getUserDetails(user.getEmail()).getUser();

        var tokenRes = jwtUtils.generateJwtOTPAccessToken(userData, false);
        String token = tokenRes.token();
        String otp = otpService.generateOTP(userData.getEmail(), token);
        log.info("OTP generated for: {} OTP IS ::::   {}", email, otp);
        setCookies(httpServletResponse, "otp_acces", token, otpExpiryTime);

        CompletableFuture.runAsync(() -> {
            try {
                mailService.sendEmail(userData.getEmail(), NotificationType.LOGIN_OTP,
                        NotificationType.LOGIN_OTP.buildContent(Map.of(
                                "otp", otp,
                                "expiry", String.valueOf(otpExpiryTime / 60)
                        )), Boolean.TRUE);
            } catch (MessagingException e) {
                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_LOGIN", String.format("Failed to send otp email to  %s. Error message %s", email, e.getMessage()), "Authentication", "auth_otpmail_500",
                        "", null);
                log.error("Failed to send OTP email to {}: {}", email, e.getMessage());
            }
        });

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_LOGIN", String.format("User %s authenticated successfully.", email), "Authentication", "auth_session_200",
                "", null);

        return InitialLoginResponse.builder()
                .status(HttpStatus.OK.value())
                .message("Login successful")
                .token(token)
                .hasAcceptedTerms(userData.getHasAcceptedTerms())
                .iat(tokenRes.iat())
                .expat(tokenRes.expat())
                .build();
    }


    public AuthEntityResponse createUser(String email, String firstName, String lastName, Long role) {

        if (userRepository.findByEmail(email.toLowerCase()).isPresent()) {
            Map<String, Object> meta = new HashMap<>();
            meta.put("failureReason", "DUPLICATE_RESOURCE");
            Map<String, Object> userdetails = new HashMap<>();
            userdetails.put("email", email);
            userdetails.put("firstName", firstName);
            userdetails.put("lastName", lastName);
            userdetails.put("roleId", role);
            meta.put("user", userdetails);
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_CREATED", String.format("Failed to create user with email %s. User with that account already exists", email), "User Creation", "user_creation_403",
                    "", meta);
            throw new DuplicateKeyException("User already exists");
        }

        RoleConfig roleConfig = roleConfigRepository.findById(role)
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_CREATED", String.format("Failed to create user with email %s. provided role with id %s does not exist.", email, role), "User Creation", "user_creation_404",
                            "USER CREATION 404", null);
                    return new IllegalArgumentException("Role not found");
                });

        if (roleConfig.getStatus() != 1) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_CREATED", String.format("Failed to create user with email %s. provided role with id %s is inactive.", email, role), "User Creation", "user_creation_403",
                    "USER CREATION 403", null);
            return AuthEntityResponse.builder()
                    .statusCode(HttpStatus.BAD_REQUEST.value())
                    .message("Provided role is not active")
                    .build();
        }

        User user = new User();
        user.setEmail(email.trim());
        user.setFirstName(firstName.trim());
        user.setLastName(lastName.trim());
        user.setStatus("Inactive");
        user.setApprovalStatus(ApprovalStatus.PENDING_ONBOARDING_APPROVAL);
        user.setFirstLogin(1);
        user.setHasAcceptedTerms(true);
        user.setRoleConfig(roleConfig);

        userRepository.save(user);

        Map<String, Object> meta = new HashMap<>();
        meta.put("email", user.getEmail());
        meta.put("fullName", user.getFirstName() + " " + user.getLastName());
        meta.put("status", user.getStatus());
        meta.put("approvalStatus", user.getApprovalStatus().name());
        meta.put("role", roleConfig.getName());
        meta.put("firstLogin", user.getFirstLogin() == 1);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_CREATED",
                String.format("User account '%s' created successfully and submitted for onboarding approval.", user.getEmail()), "User Management",
                "user_created_201", "USER CREATED 201", meta
        );

        CheckerRequest req = new CheckerRequest();
        req.setChannel(NotificationChannel.BOTH);
        req.setPermissionName("APPROVE_USER");

        req.setEntityId(user.getId().toString());
        req.setEntityType(EntityType.USER);
        req.setInitiatedBy(user.getMaker());

        req.setMakerName(user.getMaker());
        req.setActionType(ActionTypes.APPROVE_USER.toString());
        req.setEntityName(user.getEmail());
        req.setDescription("User creation approval for " + user.getFirstName() + " " + user.getLastName());
        req.setSubmittedAt(LocalDateTime.now().toString());
        req.setAppLink("/admin/user-accounts/all/" + user.getId());
        notificationService.notifyChecker(req);
        return AuthEntityResponse.builder()
                .statusCode(HttpStatus.OK.value())
                .message("User created successfully")
                .build();
    }

    public String updateUserMaker(@NonNull Long id,
                                  @NonNull String firstName,
                                  @NonNull String lastName,
                                  String email,
                                  Long roleId) {

        User user = userRepository.findById(id)
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_MODIFIED", String.format("Failed to update user account details. User with email %s does not exist.", email), "Update User", "user_update_404",
                            "USER UPDATE 404", null);
                    return new ResourceNotFoundException("User not found");
                });

        RoleConfig roleConfig = roleConfigRepository.findById(roleId)
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_MODIFIED", String.format("Failed to update user account details for %s. Role with email %f does not exist.", email, roleId), "Update User", "user_update_404",
                            "USER UPDATE 404", null);
                    return new ResourceNotFoundException("Role not found");
                });

        // deep copy via Jackson — retains ALL fields automatically
        User draftSnapshot = objectMapper.convertValue(user, User.class);

        // apply only the incoming changes on top
        draftSnapshot.setFirstName(firstName);
        draftSnapshot.setLastName(lastName);
        draftSnapshot.setEmail(email);
        draftSnapshot.setRoleConfig(roleConfig);
        draftSnapshot.setApprovalStatus(ApprovalStatus.PENDING_UPDATE_APPROVAL);

        var draft = draftsService.createDraft(id, UpdateRecordsType.USER, draftSnapshot);

        user.setApprovalStatus(ApprovalStatus.PENDING_UPDATE_APPROVAL);
        userRepository.save(user);


        Map<String, Object> meta = new HashMap<>();
        meta.put("draftId", draft.getId());
        meta.put("approvalAction", "UPDATE_SUBMITTED");
        meta.put("reason", "User details updates change requested");
        meta.put("requiresApproval", true);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_MODIFIED", String.format("maker %s updated user account details for %s.", email, roleId), "Update User", "user_update_200",
                "USER UPDATE 200", user, draftSnapshot, meta);

        CheckerRequest req = new CheckerRequest();
        req.setChannel(NotificationChannel.BOTH);
        req.setPermissionName("APPROVE_USER");

        req.setEntityId(draft.getId().toString());
        req.setEntityType(EntityType.USER);
        req.setInitiatedBy(draft.getMaker());

        req.setMakerName(draft.getMaker());
        req.setActionType(ActionTypes.APPROVE_USER_UPDATE.toString());
        req.setEntityName(user.getEmail());
        req.setDescription("User Update approval for " + user.getFirstName() + " " + user.getLastName());
        req.setSubmittedAt(LocalDateTime.now().toString());
        req.setAppLink("/admin/user-accounts/all/" + user.getId());
        notificationService.notifyChecker(req);
        return "User update submitted for approval";
    }

    public AuthEntityResponse updateUser(@NonNull Long id, @NonNull String firstName, @NonNull String lastName, Long roleId) {


        AtomicReference<AuthEntityResponse> res = new AtomicReference<>();

        userRepository.findById(id).ifPresentOrElse(myUser -> {
            String oldFirst = myUser.getFirstName();
            String oldLast = myUser.getLastName();

            AtomicReference<User> user = new AtomicReference<>(myUser);
            user.get().setFirstName(firstName.trim());
            user.get().setLastName(lastName.trim());
            if (roleId != null) {

                var role = roleConfigRepository.findById(roleId).orElseThrow(() -> new ResourceNotFoundException("Role  not found"));
                user.get().setRoleConfig(role);
            }
            user.set(this.userRepository.save(user.get()));

            // pass the before/after objects — AuditEventService.diff() will detect the changed fields automatically
            User before = new User();
            before.setFirstName(oldFirst);
            before.setLastName(oldLast);

            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_MODIFIED",
                    String.format("User account details updated successfully for %s.", user.get().getEmail()),
                    "User Management", String.valueOf(user.get().getId()), user.get().getEmail(),
                    before, user.get(), null);
            res.set(AuthEntityResponse.builder().message("User details updated successfully !").statusCode(HttpStatus.OK.value()).build());
        }, () -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_MODIFIED",
                    String.format("User details update failed. User with id %s not found.", id),
                    "User Management", "user_update_404", null, null);
            throw new UserNotFoundException("User not found!");
        });

        return res.get();
    }

    public AuthEntityResponse updateUserStatus(@NonNull String email, @NonNull String status) {
        AtomicReference<AuthEntityResponse> response = new AtomicReference<>();

        this.userRepository.findByEmail(email).ifPresentOrElse(userData -> {
            AtomicReference<User> user = new AtomicReference<>(userData);

            //audit log metadata
            Map<String, Object> meta = new HashMap<>();
            meta.put("before", user.get().getStatus());

            user.get().setStatus(status);
            user.set(this.userRepository.save(user.get()));

            switch (status) {
                case "Active" -> {
                    otpService.resetAllRetries(email);
                    meta.put("after", status);
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_ACTIVATED", String.format("Activating user account for email %s ", email), "Activate User", "user_activate_200",
                            "USER ACTIVATE 200", meta);
                }
                case "Locked" -> {
                    meta.put("after", status);
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_LOCKED", String.format("Locking user account for email %s ", email), "Lock User", "user_lock_200",
                            "USER LOCK 200", meta);
                }
                case "Deleted" -> {
                    meta.put("after", status);
                    meta.put("after", status);
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_DELETED", String.format("Deleting user account for email %s ", email), "Delete User", "user_delete_200",
                            "USER DELETE 200", meta);
                }
            }

            response.set(AuthEntityResponse.builder().message("User status updated successfully !").statusCode(HttpStatus.OK.value()).build());
        }, () -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_MODIFIED", String.format("Failed to update user account status for user with email account %s ", email), "Update User", "user_update_404",
                    "USER UPDATE 404", null);
            throw new UserNotFoundException("User not found!");
        });

        return response.get();
    }

    @Transactional
    public AuthEntityResponse updateUserPassword(@NonNull String email, @NonNull String previousPassword,
                                                 @NonNull String password) {
        AtomicReference<AuthEntityResponse> response = new AtomicReference<>();

        this.userRepository.findByEmail(email).ifPresentOrElse(userData -> {
            if (Objects.equals(userData.getStatus(), "Active")) {

                if (passwordUtil.matches(previousPassword.trim(),
                        userData.getPasswords().get(userData.getPasswords().size() - 1).getPassword())) {

                    List<UserPassword> passwords = userData.getPasswords();
                    String encodedPassword = passwordUtil.encode(password);

                    boolean passwordExists =
                            passwords.stream().anyMatch(userPassword -> userPassword.getPassword().equals(encodedPassword));

                    if (passwordExists) {
                        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_PASSWORD_CHANGED",
                                String.format("Password change failed for user %s. New password matches a previously used password.", email),
                                "User Management", "user_password_403", null, null);
                        response.set(AuthEntityResponse.builder().message("New password cannot equal old password!").statusCode(HttpStatus.FORBIDDEN.value()).build());
                        return;
                    } else {
                        UserPassword userPassword = new UserPassword();
                        userPassword.setPassword(encodedPassword);

                        if (passwords.size() == 12) {
                            passwords.remove(0);
                        }

                        passwords.add(userPassword);
                        userData.setPasswords(passwords);
                    }

                    userData.setFirstLogin(0);
                    userRepository.save(userData);

                    response.set(AuthEntityResponse.builder().message("Password updated successfully !").statusCode(HttpStatus.OK.value()).build());
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_PASSWORD_CHANGED",
                            String.format("User %s changed their own password successfully.", email),
                            "User Management", "user_password_200", null, null);
                } else {
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_PASSWORD_CHANGED",
                            String.format("Failed to change password for user %s. Previous password provided is incorrect.", email),
                            "User Management", "user_password_401", null, null);
                    response.set(AuthEntityResponse.builder().message("The previous  password you provided is " +
                                                                      "incorrect !").statusCode(HttpStatus.BAD_REQUEST.value()).build());
                }

            } else {
                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_PASSWORD_CHANGED",
                        String.format("Password change failed for user %s. Account is not active.", email),
                        "User Management", "user_password_400", null, null);
                response.set(AuthEntityResponse.builder().message(String.format("Account with the email %s is not " +
                                                                                "active ", email)).statusCode(HttpStatus.BAD_REQUEST.value()).build());
            }
        }, () -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_PASSWORD_CHANGED",
                    String.format("Failed to change password. User account with email %s not found.", email),
                    "User Management", "user_password_404", null, null);
            throw new UserNotFoundException(String.format("Account with the email %s not found ", email));
        });

        return response.get();
    }

    public void makeUpdateUserRole(@NonNull Long id, @NonNull String email, @NonNull Long roleId) {
        User user = userRepository.findById(id).orElseThrow(() -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_ROLE_MODIFIED",
                    String.format("Failed to update user role. User with id %s not found.", id),
                    "User Management", "user_role_404", null, null);
            return new UserNotFoundException("User not found!");
        });
        RoleConfig roleConfig = roleConfigRepository.findById(roleId).orElseThrow(() -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_ROLE_MODIFIED",
                    String.format("Failed to update user role for %s. Role with id %s not found.", email, roleId),
                    "User Management", "user_role_404", null, null);
            return new ResourceNotFoundException("Role not found");
        });

        String oldRole = user.getRoleConfig() != null ? user.getRoleConfig().getName() : "None";
        user.setEmail(email);
        user.setRoleConfig(roleConfig);
        user.setApprovalStatus(ApprovalStatus.PENDING_UPDATE_APPROVAL);
        draftsService.createDraft(id, UpdateRecordsType.USER, user);

        Map<String, Object> meta = new HashMap<>();
        meta.put("previousRole", oldRole);
        meta.put("newRole", roleConfig.getName());
        meta.put("approvalStatus", ApprovalStatus.PENDING_UPDATE_APPROVAL.name());
        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_ROLE_MODIFIED",
                String.format("User role update for %s submitted for approval. Role change: %s -> %s", email, oldRole, roleConfig.getName()),
                "User Management", String.valueOf(id), email, meta);
    }

    public AuthEntityResponse updateUserRole(ApprovalConfigRequest approvalConfigRequest) throws RuntimeException {
        AuthEntityResponse response = new AuthEntityResponse();
        try {
            draftsService.approveRecordsUpdated(approvalConfigRequest, UpdateRecordsType.USER);
        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_ROLE_APPROVED",
                    String.format("User role update approved for entity id %s. Status: %s", approvalConfigRequest.entityId(), approvalConfigRequest.approvalStatus()),
                    "User Management", String.valueOf(approvalConfigRequest.entityId()), null, (Map<String,Object>) null);
        } catch (Exception e) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_ROLE_APPROVED",
                    String.format("User role update approval failed for entity id %s. Error: %s", approvalConfigRequest.entityId(), e.getMessage()),
                    "User Management", String.valueOf(approvalConfigRequest.entityId()), null, (Map<String,Object>) null);
            throw e;
        }
        return response;
    }

    public UsersResponse getAllUsers(String status, ApprovalStatus approvalStatus, String searchValue, Pageable pageable) {

        Page<User> usersPage = userRepository.searchUser(approvalStatus, status, searchValue, pageable);

        if (usersPage.isEmpty()) {
            return UsersResponse.builder()
                    .status(HttpStatus.NOT_FOUND.value())
                    .message("No Users Found")
                    .build();
        }


        Page<UserData> userDataPage = usersPage.map(user -> UserData.builder()
                .id(user.getId())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .email(user.getEmail())
                .roles(userRoleMapper(user.getRoleConfig()))
                .status(user.getStatus())
                .creationDate(user.getCreationDate())
                .updateDate(user.getUpdateDate())
                .isLoggedIn(user.getIsLoggedIn())
                .approvalStatus(user.getApprovalStatus())
                .build());

        Map<String, Object> meta = new HashMap<>();
        meta.put("totalRecords", usersPage.getTotalElements());
        meta.put("pageNumber", pageable.getPageNumber());
        meta.put("pageSize", pageable.getPageSize());
        meta.put("filterStatus", status);
        meta.put("filterApprovalStatus", approvalStatus != null ? approvalStatus.name() : null);
        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_VIEWED",
                String.format("User list viewed. Total records: %d", usersPage.getTotalElements()),
                "User Management", "user_list_view", null, meta);

        return UsersResponse.builder()
                .status(HttpStatus.OK.value())
                .message("Users Found")
                .users(userDataPage)
                .build();
    }

    public UserResponse getUserDetails(@NonNull String email) {

        var user = userRepository.findByEmail(email.toLowerCase())
                .orElseThrow(() ->
                        new ResourceNotFoundException("User not found"));

        UserData data = UserData.builder()
                .id(user.getId())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .email(user.getEmail())
                .status(user.getStatus())
                .creationDate(user.getCreationDate())
                .updateDate(user.getUpdateDate())
                .isLoggedIn(user.getIsLoggedIn())
                .hasAcceptedTerms(user.getHasAcceptedTerms())
                .firstLogin(user.getFirstLogin())
                .build();

        List<UserRoleData> roles = new ArrayList<>();


        UserRoleData userRoleData = UserRoleData.builder()
                .id(user.getRoleConfig().getId())
                .name(user.getRoleConfig().getName())
                .build();

        List<PolicyConfiGRequestDTO> policies =
                roleConfigService.getPolicyRoles(user.getRoleConfig());

        userRoleData.setPolicyConfiGRequestDTOS(policies);

        roles.add(userRoleData);


        data.setRoles(userRoleData);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_VIEWED",
                String.format("User details viewed for %s.", email),
                "User Management", String.valueOf(user.getId()), user.getEmail(), (Map<String,Object>) null);

        return UserResponse.builder()
                .status(HttpStatus.OK.value())
                .message("User Details Found")
                .user(data)
                .build();
    }

    public UsersResponse getUsersByStatus(String status, Pageable pageable) {

        Page<User> usersPage = userRepository.findByStatus(status, pageable);

        if (usersPage.isEmpty()) {
            return UsersResponse.builder()
                    .status(HttpStatus.NOT_FOUND.value())
                    .message("No Users Found")
                    .build();
        }

        Page<UserData> userDataPage = usersPage.map(user -> UserData.builder()
                .id(user.getId())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .email(user.getEmail())
                .status(user.getStatus())
                .creationDate(user.getCreationDate())
                .updateDate(user.getUpdateDate())
                .isLoggedIn(user.getIsLoggedIn())
                .roles(userRoleMapper(user.getRoleConfig()))
                .build());

        Map<String, Object> meta = new HashMap<>();
        meta.put("totalRecords", usersPage.getTotalElements());
        meta.put("pageNumber", pageable.getPageNumber());
        meta.put("pageSize", pageable.getPageSize());
        meta.put("filterStatus", status);
        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_VIEWED",
                String.format("Users by status '%s' viewed. Total records: %d", status, usersPage.getTotalElements()),
                "User Management", "user_list_by_status", null, meta);

        return UsersResponse.builder()
                .status(HttpStatus.OK.value())
                .message("Users Found")
                .users(userDataPage)
                .build();
    }

    public Boolean adminResetPassword(String email) throws MakerCheckerFailException, MailServiceException {
        String adminEmail =
                ((User) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getEmail();

        if (adminEmail.equalsIgnoreCase(email.trim())) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_PASSWORD_RESET",
                    String.format("Admin password reset blocked. Admin %s attempted to reset their own password.", adminEmail),
                    "User Management", "user_password_reset_403", null, (Map<String,Object>) null);
            throw new MakerCheckerFailException();
        }

        Optional<User> userOpt = userRepository.findByEmail(email);

        if (userOpt.isPresent()) {
            User user = userOpt.get();

            String password = passwordGenerator.generatePassword();
            String encodedPassword = passwordUtil.encode(password);

            List<UserPassword> passwords = user.getPasswords();
            UserPassword userPassword = new UserPassword();
            userPassword.setPassword(encodedPassword);
            user.setFirstLogin(1);

            if (passwords.size() == 12) {
                passwords.remove(0);
            }
            passwords.add(userPassword);
            user.setPasswords(passwords);


//            if (production)
            try {
                CompletableFuture.runAsync(() -> {
                    try {
                        mailService.sendEmail(email, NotificationType.PASSWORD_RESET, NotificationType.PASSWORD_RESET.buildContent(Map.of("password", password)), true);
                    } catch (MessagingException e) {
//                     throw new RuntimeException(e);
                        log.error(e.getMessage());
                    }
                });
            } catch (MailServiceException e) {
                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_PASSWORD_RESET",
                        String.format("Admin password reset for %s interrupted. Mail service error: %s", email, e.getMessage()),
                        "User Management", String.valueOf(user.getId()), email, (Map<String,Object>) null);
                throw new MailServiceException("Unable to complete user password reset. The system encountered an issue while sending the credentials notification email.");
            }
            userRepository.save(user);
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_PASSWORD_RESET",
                    String.format("Admin %s reset password for user %s successfully.", adminEmail, email),
                    "User Management", String.valueOf(user.getId()), email, Map.of("adminEmail", adminEmail));
            return true;
        } else {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_PASSWORD_RESET",
                    String.format("Admin password reset failed. User account with email %s not found.", email),
                    "User Management", "user_password_reset_404", null, (Map<String,Object>) null);
            return false;
        }
    }

    public LoginResponse otp(OtpRequest otp, HttpServletResponse httpServletResponse, HttpServletRequest httpServletRequest) throws MaximumRetriesException {
        String token = jwtUtils.getValueFromCookie(httpServletRequest, "otp_acces");

        if (!jwtUtils.validateJwtAccessToken(token, "OTP_access")) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_OTP_VERIFICATION",
                    String.format("OTP verification failed for user %s. Invalid or expired session token.", otp.getEmail()),
                    "Authentication", "auth_otp_401", null, (Map<String,Object>) null);
            throw new IllegalArgumentException("Invalid session");
        }

        String otpEmail = otp.getEmail().toLowerCase();
        UserData userData = getUserDetails(otpEmail).getUser();


        if (!this.otpService.validateOtp(otpEmail, otp.getOtp())) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_OTP_VERIFICATION",
                    String.format("OTP verification failed for user %s. Invalid OTP provided.", otpEmail),
                    "Authentication", "auth_otp_401", null, (Map<String,Object>) null);
            throw new ResourceValidationException("Invalid OTP please resend or try to login again");
        }

        // Generate tokens
        var jwtResponse = jwtUtils.generateJwtAccessToken(userData, true);
        String accessToken = jwtResponse.token();
        String refreshToken = jwtUtils.generateJwtRefreshToken(userData);

        User user = userRepository.findByEmail(otpEmail).orElseThrow(() -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_OTP_VERIFICATION",
                    String.format("OTP verification failed. User account not found for email %s.", otpEmail),
                    "Authentication", "auth_otp_404", null, (Map<String,Object>) null);
            return new UserNotFoundException("Something went wrong. Please wait and try again.");
        });

        if (!user.getHasAcceptedTerms()) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_OTP_VERIFICATION",
                    String.format("OTP verification blocked for user %s. Terms and conditions not accepted.", otpEmail),
                    "Authentication", String.valueOf(user.getId()), otpEmail, (Map<String,Object>) null);
            throw new TermsNotAcceptedException();
        }

        user.setLastLogin(new Timestamp(System.currentTimeMillis()));
        user.setIsLoggedIn(1);

        String existingDeviceId = jwtUtils.getValueFromCookie(httpServletRequest, "deviceId");
        setCookies(httpServletResponse, "accessToken", accessToken, jwtExpiryInMinutes * 60);
        setCookies(httpServletResponse, "refreshToken", refreshToken, refreshTokenExpiryInDays * 24 * 60 * 60);

        if (existingDeviceId == null) {
            String newDeviceId = setDeviceId();
            setCookies(httpServletResponse, "deviceId", newDeviceId, 604800);

            var deviceIdRecord = setDeviceIdList(httpServletRequest, newDeviceId);
            user.getDeviceId().add(deviceIdRecord);
        } else {
            boolean isKnownDevice = user.getDeviceId().stream()
                    .anyMatch(d -> d.deviceId().equals(existingDeviceId));
            if (!isKnownDevice) {
            }
        }

        userRepository.save(user);

        LoginData authResponse = LoginData.builder()
//                .token(accessToken)
//                .refreshToken(refreshToken)
                .id(userData.getId())
                .firstName(userData.getFirstName())
                .lastName(userData.getLastName())
                .email(userData.getEmail())
                .firstLogin(userData.getFirstLogin())
                .hasAcceptedTerms(userData.getHasAcceptedTerms())
                .roles(userData.getRoles())
                .build();

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_LOGIN",
                String.format("User %s completed OTP verification and logged in successfully.", otpEmail),
                "Authentication", String.valueOf(user.getId()), otpEmail, (Map<String,Object>) null);
        if (user.getStatus().equals("PASWORD_RESET")) {
            generateAndSendPassword(user);
            return LoginResponse.builder()
                    .status(HttpStatus.OK.value())
                    .message("New password sent Email to assist with reset")
                    .user(authResponse)
                    .iat(jwtResponse.iat())
                    .expat(jwtResponse.expat())
                    .build();
        }
        return LoginResponse.builder()
                .status(HttpStatus.OK.value())
                .message("Login successful")
                .user(authResponse)
                .iat(jwtResponse.iat())
                .expat(jwtResponse.expat())
                .build();
    }

    public AuthResponse refreshToken(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse) throws MaximumRetriesException {
//        otpService.validateJwtToken(authRequest.getAccessToken(), "Access");
//        String accessToken = jwtUtils.getValueFromCookie(httpServletRequest,"accessToken");
        String refreshToken = jwtUtils.getValueFromCookie(httpServletRequest, "refreshToken");


        if (!jwtUtils.validateJwtAccessToken(refreshToken, "Refresh")) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_TOKEN_REFRESH",
                    "Token refresh failed. Invalid or expired refresh token.",
                    "Authentication", "auth_refresh_401", null, (Map<String,Object>) null);
            throw new TokenValidationException("Session expired, Please logout and login back in");
        }

        String email = jwtUtils.getUserNameFromJwtToken(refreshToken);
        UserData userData = getUserDetails(email).getUser();
        var jwtResponse = jwtUtils.generateJwtAccessToken(userData, true);
        String accessToken = jwtResponse.token();
        String newRefreshToken = jwtUtils.generateJwtRefreshToken(userData);
//        otpService.saveToken(email, accessToken, newRefreshToken);
        setCookies(httpServletResponse, "accessToken", accessToken, jwtExpiryInMinutes * 60);
        CompletableFuture.runAsync(() -> {
            var user = userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
            user.setLastRefreshedAt(LocalDateTime.now());
            userRepository.save(user);
        });

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_TOKEN_REFRESH",
                String.format("Access token refreshed successfully for user %s.", email),
                "Authentication", "auth_refresh_200", email, (Map<String,Object>) null);

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(newRefreshToken)
                .iat(jwtResponse.iat())
                .expAt(jwtResponse.expat())
                .build();
    }

    public void adminKickOut(String email) throws RuntimeException {
        Optional<User> userOpt = this.userRepository.findByEmail(email);
        log.warn("api email :::  {}  user :::{}", email, userOpt);
        String adminEmail =
                ((User) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getEmail();
        if (userOpt.isPresent()) {
            User user = userOpt.get();

            if (user.getEmail().trim().toLowerCase().equals(adminEmail.toLowerCase().trim())) {
                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_KICKED_OUT",
                        String.format("Admin kickout blocked. Admin %s attempted to kick themselves out.", adminEmail),
                        "User Management", "user_kickout_403", null, (Map<String,Object>) null);
                throw new ForbiddenOperationException("You cannot kick yourself out of the system");
            }

            if (user.getIsLoggedIn() == 0) {
                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_KICKED_OUT",
                        String.format("Admin kickout failed. User %s is not currently logged in.", email),
                        "User Management", String.valueOf(user.getId()), email, (Map<String,Object>) null);
                throw new ForbiddenOperationException("User is not logged in");
            } else {
                user.setIsLoggedIn(0);
                otpService.invalidateAllOtps(email);
                otpService.deletePreviousTokens(email);
                user.setTokenRevokedAt(LocalDateTime.now());
                userRepository.save(user);
                auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_KICKED_OUT",
                        String.format("Admin %s forcefully terminated the active session for user %s.", adminEmail, user.getEmail()),
                        "User Management", String.valueOf(user.getId()), user.getEmail(), Map.of(
                                "adminEmail", adminEmail,
                                "targetUserId", user.getId(),
                                "targetEmail", user.getEmail()
                        ));
            }
        } else {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_KICKED_OUT",
                    String.format("Admin kickout failed. User account with email %s not found.", email),
                    "User Management", "user_kickout_404", null, (Map<String,Object>) null);
            throw new UserNotFoundException("User not found");
        }
    }

    public String resendOtp(String email, HttpServletResponse httpServletResponse) throws MailServiceException {
        UserData userData = getUserDetails(email.toLowerCase()).getUser();
        long now = (new Date()).getTime();
        long exp = now + (long) otpExpiryTime * 60 * 1000;
        Date expDate = new Date(exp);
        var jwtRes = jwtUtils.generateJwtOTPAccessToken(userData, false);
        String jwt = jwtRes.token();
        String otp = otpService.generateOTP(userData.getEmail(), jwt);
        setCookies(httpServletResponse, "otp_acces", jwt, otpExpiryTime);

        log.info("Your OTP is: {}", otp);

//        if (production)
        CompletableFuture.runAsync(() -> {
                    try {
                        this.mailService.sendEmail(email, NotificationType.LOGIN_OTP, NotificationType.LOGIN_OTP.buildContent(Map.of("otp", otp, "expiry", String.valueOf(otpExpiryTime / 60))) + otp, true);
                    } catch (MailServiceException e) {
                        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_OTP_RESEND",
                                String.format("Failed to resend OTP email to user %s. Mail service error: %s", email, e.getMessage()),
                                "Authentication", "auth_otp_resend_500", null, (Map<String,Object>) null);
                        throw new MailServiceException("Something went wrong. Please wait and try again");
                    } catch (MessagingException e) {
                        throw new RuntimeException(e);
                    }
                    auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_OTP_RESEND",
                            String.format("OTP resent successfully to user %s.", email),
                            "Authentication", "auth_otp_resend_200", null, (Map<String,Object>) null);
                }
        );
        return jwt;

    }

    public void logOut(String emailUser, HttpServletResponse httpServletResponse, HttpServletRequest httpServletRequest) {
        String cookieToken = jwtUtils.getValueFromCookie(httpServletRequest, "accessToken");

        Optional<User> userOpt = userRepository.findByEmail(emailUser);
        String userEmail = "";

        if (userOpt.isPresent()) {
            var deviceId = jwtUtils.getValueFromCookie(httpServletRequest, "deviceId");
            userEmail = userOpt.get().getEmail();
            User user = userOpt.get();
            user.setIsLoggedIn(0);
            if (deviceId != null && user.getDeviceId() != null) {
                user.getDeviceId().removeIf(d -> deviceId.equals(d.deviceId()));
            }
            user.setTokenRevokedAt(LocalDateTime.now());
            userRepository.save(user);

        }

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_LOGOUT",
                String.format("User %s logged out successfully.", userEmail),
                "Authentication", "auth_logout_200", null, (Map<String,Object>) null);
        this.otpService.deletePreviousTokens(emailUser);
        clearAllCookies(httpServletRequest, httpServletResponse);

    }

    public void acceptTerms() {
        UserDetails userDetails = (UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        Optional<User> user = userRepository.findByEmail(userDetails.getUsername());
        String email = userDetails.getUsername();

        if (user.isPresent()) {
            user.get().setHasAcceptedTerms(true);
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_ACCEPTED_TERMS",
                    String.format("User %s accepted the system terms and conditions.", email),
                    "Authentication", String.valueOf(user.get().getId()), email, (Map<String,Object>) null);
            userRepository.save(user.get());
        } else {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_ACCEPTED_TERMS",
                    String.format("Terms acceptance failed. User account with email %s not found.", email),
                    "Authentication", "auth_terms_404", null, (Map<String,Object>) null);
            throw new UserNotFoundException("User could not be found");
        }
    }

    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    @EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    @Transactional
    protected void acceptAuto() {
        userRepository.acceptTerms();
    }


    public String forgotPasswordRequest(PassweordForgotRequest passweordForgotRequest) throws ChangeSetPersister.NotFoundException, MessagingException {
        var user = userRepository.findByEmail(passweordForgotRequest.email()).orElseThrow(() -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_FORGOT_PASSWORD",
                    String.format("Forgot password request failed. User account with email %s not found.", passweordForgotRequest.email()),
                    "User Management", "user_forgot_password_404", null, (Map<String,Object>) null);
            return new UserNotFoundException("User not found");
        });
        var otpvalue = otpService.generateOTP(user.getEmail());
        mailService.sendEmail(user.getEmail(), NotificationType.PASSWORD_FORGOT_REQUEST, NotificationType.PASSWORD_FORGOT_REQUEST.buildContent(Map.of("otp", otpvalue)), true);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_FORGOT_PASSWORD",
                String.format("Forgot password OTP sent successfully to user %s.", user.getEmail()),
                "User Management", String.valueOf(user.getId()), user.getEmail(), (Map<String,Object>) null);
        return "Otp sent to your email";
    }


    public void confirmForgotPassword(ConfirmForgotPasswordRequestDto confirmForgotPasswordRequestDto) {
        var user = userRepository.findByEmail(confirmForgotPasswordRequestDto.email()).orElseThrow(() -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_CONFIRM_FORGOT_PASSWORD",
                    String.format("Confirm forgot password failed. User account with email %s not found.", confirmForgotPasswordRequestDto.email()),
                    "User Management", "user_confirm_forgot_404", null, (Map<String,Object>) null);
            return new UserNotFoundException("User not found");
        });

        if (otpService.validateOtp(confirmForgotPasswordRequestDto.email(), confirmForgotPasswordRequestDto.otp())) {

            UserPassword userPassword = new UserPassword();
            userPassword.setPassword(passwordUtil.encode(confirmForgotPasswordRequestDto.newPassword()));
            List<UserPassword> userPasswords = new ArrayList<>();
            userPasswords.add(userPassword);

            user.setPasswords(userPasswords);
            userRepository.save(user);

            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_CONFIRM_FORGOT_PASSWORD",
                    String.format("Password reset via forgot password completed successfully for user %s.", confirmForgotPasswordRequestDto.email()),
                    "User Management", String.valueOf(user.getId()), user.getEmail(), (Map<String,Object>) null);
        } else {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_CONFIRM_FORGOT_PASSWORD",
                    String.format("Confirm forgot password failed for user %s. Invalid OTP provided.", confirmForgotPasswordRequestDto.email()),
                    "User Management", String.valueOf(user.getId()), user.getEmail(), (Map<String,Object>) null);
        }
    }


    public UserData getUserById(Long id) {
        var user = userRepository.findById(id).orElseThrow(() -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_VIEWED",
                    String.format("User view failed. User with id %s not found.", id),
                    "User Management", "user_view_404", null, (Map<String,Object>) null);
            return new UserNotFoundException("User not found");
        });

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_VIEWED",
                String.format("User details viewed for user id %s (%s).", id, user.getEmail()),
                "User Management", String.valueOf(id), user.getEmail(), (Map<String,Object>) null);
        return userResponseMapper(user);
    }

    private UserData userResponseMapper(User user) {
        return UserData.builder()

                .id(user.getId())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .email(user.getEmail())
                .status(user.getStatus())
                .creationDate(user.getCreationDate())
                .updateDate(user.getUpdateDate())
                .isLoggedIn(user.getIsLoggedIn())
                .roles(userRoleMapper(user.getRoleConfig()))
                .build();
    }

    private UserRoleData userRoleMapper(RoleConfig roleConfig) {

        return UserRoleData.builder()
                .id(roleConfig.getId())
                .name(roleConfig.getName())
                .policyConfiGRequestDTOS(roleConfigService.getPolicyRoles(roleConfig))
                .build();
    }


    public void approveUser(ApprovalConfigRequest approvalConfigRequest, UpdateRecordsType updateRecordsType) {
        var user = userRepository.findById(approvalConfigRequest.entityId()).orElseThrow(() -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_APPROVED",
                    String.format("User approval failed. User with id %s not found.", approvalConfigRequest.entityId()),
                    "User Management", "user_approval_404", null, (Map<String,Object>) null);
            return new ResourceNotFoundException("User not found");
        });
        if (approvalConfigRequest.approvalStatus() == ApprovalStatus.APPROVED && user.getStatus().equals("Inactive")) {

            user.setApprovalStatus(approvalConfigRequest.approvalStatus());
            user.setApprovalRemarks(approvalConfigRequest.remarks());
            user.setStatus("Active");

            userRepository.save(user);

            Map<String, Object> meta = new HashMap<>();
            meta.put("userId", user.getId());
            meta.put("email", user.getEmail());
            meta.put("firstName", user.getFirstName());
            meta.put("lastName", user.getLastName());
            meta.put("approvalStatus", approvalConfigRequest.approvalStatus().name());
            meta.put("newStatus", "Active");
            meta.put("role", user.getRoleConfig() != null ? user.getRoleConfig().getName() : "None");
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_APPROVED",
                    String.format("User %s approved and activated successfully.", user.getEmail()),
                    "User Management", String.valueOf(user.getId()), user.getEmail(), meta);
        } else {
            draftsService.approveRecordsUpdated(approvalConfigRequest, updateRecordsType);

            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_APPROVED",
                    String.format("User approval action completed for %s. Status: %s", user.getEmail(), approvalConfigRequest.approvalStatus()),
                    "User Management", String.valueOf(user.getId()), user.getEmail(), (Map<String,Object>) null);
        }
    }

    public void deleteUser(String email) {
        var user = userRepository.findByEmail(email).orElseThrow(() -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_DELETED",
                    String.format("User deletion failed. User account with email %s not found.", email),
                    "User Management", "user_delete_404", null, (Map<String,Object>) null);
            return new UserNotFoundException("User not found");
        });
        user.setApprovalStatus(ApprovalStatus.PENDING_DELETE_APPROVAL);
        userRepository.save(user);

        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_DELETED",
                String.format("User %s submitted for deletion approval.", email),
                "User Management", String.valueOf(user.getId()), user.getEmail(), Map.of(
                        "userId", user.getId(),
                        "email", user.getEmail(),
                        "firstName", user.getFirstName(),
                        "lastName", user.getLastName(),
                        "status", user.getStatus(),
                        "role", user.getRoleConfig() != null ? user.getRoleConfig().getName() : "None"
                ));
    }

    private DeviceIdList setDeviceIdList(HttpServletRequest httpServletRequest,
                                         String deviceId) {
        log.warn("Http Servlet Request http request {}", httpServletRequest);
        return new DeviceIdList(
                deviceId,
                null, null
        );
    }


    private void generateAndSendPassword(User user) {
        String password = passwordGenerator.generatePassword();
        UserPassword userPassword = new UserPassword();
        userPassword.setPassword(passwordUtil.encode(password));
        List<UserPassword> userPasswords = new ArrayList<>();
        userPasswords.add(userPassword);

        user.setPasswords(userPasswords);

        try {
            mailService.sendEmail(user.getEmail(), NotificationType.PASSWORD,
                    NotificationType.PASSWORD.buildContent(Map.of(
                            "password", password, "username", user.getEmail(), "appLink", applicationLink
                    ))
                    , true);

            user = userRepository.save(user);

            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_PASSWORD_GENERATED",
                    String.format("Password generated and sent successfully to user %s.", user.getEmail()),
                    "User Management", String.valueOf(user.getId()), user.getEmail(), (Map<String,Object>) null);

        } catch (MailServiceException | MessagingException e) {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.ERROR, AuditStatus.FAILURE, "USER_PASSWORD_GENERATED",
                    String.format("Password generation for user %s failed. Error: %s", user.getEmail(), e.getMessage()),
                    "User Management", String.valueOf(user.getId()), user.getEmail(), (Map<String,Object>) null);
            if (e instanceof MailServiceException) {
                throw new MailServiceException("Unable to complete user creation. The system encountered an issue while sending the credentials notification email.");
            }
            throw new RuntimeException(e);
        }
    }

    public void logoutOtherDevices(String userEmail) {
        User user = userRepository.findByEmail(userEmail).orElseThrow(() -> {
            auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "USER_LOGOUT", 
                    String.format("Failed to logout user %s on all devices. User account not found.", userEmail), 
                    "Authentication", "auth_failed_404", "", (Map<String,Object>) null);
            return new UserNotFoundException("User not found");
        });
        user.setTokenRevokedAt(LocalDateTime.now());
        user.setIsLoggedIn(0);
        userRepository.save(user);
        auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "USER_LOGOUT", 
                String.format("Logged out user %s on all active devices.", userEmail), 
                "Authentication", String.valueOf(user.getId()), userEmail, (Map<String,Object>) null);
    }
}
