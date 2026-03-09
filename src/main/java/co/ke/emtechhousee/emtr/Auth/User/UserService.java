package co.ke.emtechhousee.emtr.Auth.User;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.AuthEntityResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.InitialLoginResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.LoginResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.UserResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User.UsersResponse;
import co.ke.emtechhousee.emtr.Auth.Data.Role.RoleAccessRights;
import co.ke.emtechhousee.emtr.Auth.Data.User.LoginData;
import co.ke.emtechhousee.emtr.Auth.Data.User.UserData;
import co.ke.emtechhousee.emtr.Auth.Data.User.UserRoleData;
import co.ke.emtechhousee.emtr.Auth.Otp.OtpService;
import co.ke.emtechhousee.emtr.Auth.Role.AccessRight;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigRepository;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigService;
import co.ke.emtechhousee.emtr.Auth.User.Request.ConfirmForgotPasswordRequestDto;
import co.ke.emtechhousee.emtr.Auth.User.Request.PassweordForgotRequest;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PolicyConfiGRequestDTO;
import co.ke.emtechhousee.emtr.MailComponent.enums.NotificationType;
import co.ke.emtechhousee.emtr.Utils.Consants.SYSTEM_MODULES;
import co.ke.emtechhousee.emtr.baseclass.BaseConfig;
import co.ke.emtechhousee.emtr.Auth.User.Request.OtpRequest;
import co.ke.emtechhousee.emtr.Auth.User.Response.AuthResponse;
import co.ke.emtechhousee.emtr.Auth.UserPasswords.UserPassword;
import co.ke.emtechhousee.emtr.Auth.Utilities.PasswordGenerator;
import co.ke.emtechhousee.emtr.Auth.Utilities.PasswordUtil;
import co.ke.emtechhousee.emtr.Auth.exceptions.ForbiddenOperationException;
import co.ke.emtechhousee.emtr.Auth.exceptions.TermsNotAcceptedException;
import co.ke.emtechhousee.emtr.Auth.exceptions.TokenValidationException;
import co.ke.emtechhousee.emtr.Auth.exceptions.UserNotFoundException;
import co.ke.emtechhousee.emtr.AuthenticationModule.Security.JwtUtils;
import co.ke.emtechhousee.emtr.MailComponent.MailService;
import co.ke.emtechhousee.emtr.exceptions.custom.*;
import jakarta.annotation.PostConstruct;
import jakarta.mail.MessagingException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.transaction.Transactional;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.crossstore.ChangeSetPersister;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.util.ObjectUtils;

import java.sql.Timestamp;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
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
    private final AuditTrailProvider audit;

    private final MailService mailService;
    private final RoleConfigService roleConfigService;
    @Value("${production}")
    private boolean production;

    //    public RoleConfig validateUser(@NonNull String email) {
//        RoleConfig roles = null;
//
//        this.userRepository.findByEmail(email.trim()).ifPresent(user -> {
//            if (Objects.equals(user.getStatus(), "Active")) {
//              roles=  this.userRoles(user, true);
//            }
//        });
//
//    }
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
//        if (activeOnly) {
//            return this.userRoleRepository.findAllByUser(user).stream().map(UserRole::getRole).collect(Collectors.toList());
//        } else {
//            return this.userRoleRepository.findAllByUserAndStatus(user, 1).stream().map(UserRole::getRole).collect(Collectors.toList());
//        }
        return userRepository.findByEmail(user.getEmail()).orElseThrow(() -> new ResourceNotFoundException("User not found")).getRoleConfig();
    }

    public InitialLoginResponse authenticateUser(@NonNull String email, @NonNull String password, HttpServletRequest httpServletRequest) {
        AtomicReference<InitialLoginResponse> response = new AtomicReference<>();
        var userDets = userRepository.findByEmail(email.trim());
        if (userDets.isEmpty()) {
            throw new ResourceNotFoundException("Incorrect username or password");

        }
        log.warn(":::::: {}", userDets);
//                .orElseThrow(()-> new ResourceNotFoundException("Incorrect username or password"));
        userDets.ifPresentOrElse(user -> {
            if (Objects.equals(user.getStatus(), "Active")) {
                if (!otpService.validateLoginRetries(email)) {
                    updateUserStatus(email, "Locked");
                    response.set(InitialLoginResponse.builder().status(HttpStatus.FORBIDDEN.value()).message("Maximum login " +
                            "retries have been reached. Your account has been locked. Contact your system admin").build());
                    audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.FAILED, null, "Exceeded maximum login retries; account locked for user:", email);
                    return;
                }

                Calendar lastLogin = Calendar.getInstance();
                lastLogin.setTime(user.getLastLogin());
                Calendar now = Calendar.getInstance();
                now.setTime(new Date());

                lastLogin.add(Calendar.MINUTE, 10);

                if (user.getIsLoggedIn() == 1 && lastLogin.after(now)
//                        &&getCookieValue(httpServletRequest,"deviceId")!= null
                ) {
                    response.set(InitialLoginResponse.builder().status(HttpStatus.FORBIDDEN.value()).message("User cannot " +
                            "login to have more than one session").build());
                    audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.FAILED, null, "Attempted multiple session login for user: ", email);
                    return;
                }
                var storedPass = user.getPasswords();
                if (storedPass == null || storedPass.isEmpty()) {
                    throw new RuntimeException("Please reset your password first");
                }
                log.warn(":::::::::: {}", storedPass.toString());
                var storedPassword = storedPass.getLast().getPassword();

                if (passwordUtil.matches(password.trim(), storedPassword
                )) {

                    UserData userData = getUserDetails(user.getEmail()).getUser();
//                    UserData userData = UserData(user);

                    if (user.getEmail().equalsIgnoreCase("no-reply@equitybank.co.ke") && user.getFirstLogin() == 0) {
                        response.set(InitialLoginResponse.builder().status(HttpStatus.UNAUTHORIZED.value()).message("Account" +
                                " Is Deactivated").build());
                        return;
                    }

                    String token = jwtUtils.generateJwtAccessToken(userData, false);
                    String otp = this.otpService.generateOTP(userData.getEmail(), token);
                    log.info("Otp is: {}", otp);
                    log.warn("userDetails {}", userData);

                    try {
//                        if (production)
                        CompletableFuture.runAsync(() ->
                                {
                                    try {
                                        mailService.sendEmail(userData.getEmail(), NotificationType.LOGIN_OTP, NotificationType.LOGIN_OTP.getSubject() + otp, Boolean.TRUE);
                                    } catch (MessagingException e) {
                                        throw new RuntimeException(e);
                                    }
                                }
                        );
                        response.set(InitialLoginResponse.builder().status(HttpStatus.OK.value()).message("Login successful")
                                .token(token).hasAcceptedTerms(userData.getHasAcceptedTerms()).build());
                        audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.SUCCESS, null, "User logged in successfully: " + email);
                    } catch (MailServiceException e) {
                        log.error("Login mail service error {}", e.getMessage());
                        audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.FAILED, null, "Login process interrupted; mail service error while sending OTP to: " + email);
                        throw new MailServiceException("We couldn’t complete your login at this time. Please try again later. If the issue persists, contact your system administrator.");
                    }
                } else {
                    log.info("Passwords do not match");
                    //to-do lock user if password is invalid 5 times
                    response.set(InitialLoginResponse.builder().status(HttpStatus.BAD_REQUEST.value()).message("Incorrect username or password").build());
                    audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.FAILED, null, "Login process failed; Invalid credentials provided for user: " + email);
                }
            } else {
                log.info("Account is inactive");
                response.set(InitialLoginResponse.builder().status(HttpStatus.BAD_REQUEST.value()).message("Account is " +
                        "inactive. Please contact your system admin.").build());
                audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.FAILED, null, "Login attempt failed; Inactive account for user: " + email);
            }
        }, () -> {
            log.info("Error login no user account found");
            response.set(InitialLoginResponse.builder().status(HttpStatus.BAD_REQUEST.value()).message("Incorrect username or password").build());
            audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.FAILED, null, "Login attempt failed; Invalid user account for email: " + email);
        });

        return response.get();
    }

    public AuthEntityResponse createUser(@NonNull String email, @NonNull String firstName, @NonNull String lastName,
                                         @NonNull Long role) {
        AtomicReference<AuthEntityResponse> res = new AtomicReference<>();

        userRepository.findByEmail(email).ifPresentOrElse(myUser -> {
            res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format(
                    "User with the email %s already exists ", email)).build());
        }, () -> this.roleConfigRepository.findById(role).ifPresentOrElse(roleConfig -> {
            if (roleConfig.getStatus().compareTo(1) == 0) {
                User user = new User();
                user.setEmail(email.trim());
                user.setFirstName(firstName.trim());
                user.setLastName(lastName.trim());
                user.setStatus("Active");
                user.setFirstLogin(1);
                user.setHasAcceptedTerms(true);
                user.setRoleConfig(roleConfig);


                String password = passwordGenerator.generatePassword();
                System.out.println(password);
                UserPassword userPassword = new UserPassword();
                userPassword.setPassword(passwordUtil.encode(password));
                List<UserPassword> userPasswords = new ArrayList<>();
                userPasswords.add(userPassword);

                user.setPasswords(userPasswords);

                try {
//                    if (production)
                    mailService.sendEmail(user.getEmail(), NotificationType.PASSWORD,
                            NotificationType.PASSWORD.getSubject() + password + "  Do not share your password with anyone"
                            , true);

                    user = userRepository.save(user);

//                    UserRole usr = new UserRole();
//                    usr.setRole(roleConfig);
//                    usr.setUser(user);
//                    usr.setCreation_date(new Timestamp(new Date().getTime()));
//                    usr.setStatus(1);
//                    usr.setUpdate_date(new Timestamp(new Date().getTime()));

//                   var use= userRoleRepository.save(usr);
                    audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.CREATE, AuditEventStatus.SUCCESS, null, "Creating user:", user.getEmail(), "with role", roleConfig.getName());
                    res.set(AuthEntityResponse.builder().message("User created successfully").statusCode(HttpStatus.OK.value()).build());
                } catch (MailServiceException e) {
                    audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.CREATE, AuditEventStatus.FAILED, null, "User account creation interrupted; mail service error while sending credentials to: " + email);
                    throw new MailServiceException("Unable to complete user creation. The system encountered an issue while sending the credentials notification email.");
                } catch (MessagingException e) {
                    throw new RuntimeException(e);
                }
            } else {
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message("Provided " +
                        "role is not active").build());
                audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.CREATE, AuditEventStatus.FAILED, null, "User account creation failed; Provided role:", roleConfig.getName(), " is not active", roleConfig.getName());
            }
        }, () -> res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message("Provided " +
                "role is not found").build())));
        return res.get();
    }

    public boolean assignRole(@NonNull User user, @NonNull RoleConfig role, boolean activate) {
        AtomicBoolean res = new AtomicBoolean();
//
//        this.userRepository.findById(user.getId()).ifPresentOrElse(userData -> {
//            if (Objects.equals(userData.getStatus(), "Active")) {
//                this.roleConfigRepository.findById(role.getId()).ifPresentOrElse(myRole -> {
//                    if (myRole.getStatus().compareTo(1) == 0) {
//                        userRoleRepository.findByUserAndRole(userData, myRole).ifPresentOrElse(ur -> {
//                            AtomicReference<UserRole> userRole = new AtomicReference<>(ur);
//                            if (activate) {
//                                userRole.get().setStatus(1); /* 1 - activate */
//                            } else {
//                                userRole.get().setStatus(2); /* 2 - disabled */
//                            }
//
//                            userRole.set(this.userRoleRepository.save(userRole.get()));
//
//                            res.set(true);
//                        }, () -> {
//                            if (activate) {
//                                AtomicReference<UserRole> userRole = new AtomicReference<>(new UserRole());
//                                userRole.get().setUser(userData);
//                                userRole.get().setRole(myRole);
//                                userRole.get().setStatus(1);
//                                userRole.set(this.userRoleRepository.save(userRole.get()));
//                                res.set(true);
//                            }
//                        });
//                    } else {
//                        res.set(false);
//                    }
//                }, () -> {
//                    res.set(false);
//                });
//            } else {
//                res.set(false);
//            }
//        }, () -> {
//            res.set(false);
//        });

        return res.get();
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
                var role = roleConfigRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Role  not found"));
                user.get().setRoleConfig(role);
            }
            user.set(this.userRepository.save(user.get()));

            Map<String, Object> changes = Map.of(
                    "firstName", Map.of("from", oldFirst, "to", firstName),
                    "lastName", Map.of("from", oldLast, "to", lastName)
            );

            audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE, AuditEventStatus.SUCCESS, changes, "Updating user details for user", user.get().getEmail());
            res.set(AuthEntityResponse.builder().message("User details updated successfully !").statusCode(HttpStatus.OK.value()).build());
        }, () -> {
            audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE, AuditEventStatus.FAILED, null, "Updating user details attempt failed for user with invalid id:", String.valueOf(id));
            throw new UserNotFoundException("User not found!");
        });

        return res.get();
    }

    public AuthEntityResponse updateUserStatus(@NonNull String email, @NonNull String status) {
        AtomicReference<AuthEntityResponse> response = new AtomicReference<>();

        this.userRepository.findByEmail(email).ifPresentOrElse(userData -> {
            AtomicReference<User> user = new AtomicReference<>(userData);
            user.get().setStatus(status);

            user.set(this.userRepository.save(user.get()));

            switch (status) {
                case "Active" -> {
                    audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.ACTIVATE, AuditEventStatus.SUCCESS, null, "Activating user:", user.get().getEmail());
                    otpService.resetAllRetries(email);
                }
                case "Locked" ->
                        audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.LOCK, AuditEventStatus.SUCCESS, null, "Locking user:", user.get().getEmail());
                case "Deleted" ->
                        audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.DELETE, AuditEventStatus.SUCCESS, null, "Deleting user:", user.get().getEmail());
            }

            response.set(AuthEntityResponse.builder().message("User status updated successfully !").statusCode(HttpStatus.OK.value()).build());
        }, () -> {
            audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE, AuditEventStatus.FAILED, null, "Updating user details attempt failed for invalid user:", email);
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
                    audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE, AuditEventStatus.SUCCESS, null, "Updating own password");
                } else {
                    response.set(AuthEntityResponse.builder().message("The previous  password you provided is " +
                            "incorrect !").statusCode(HttpStatus.BAD_REQUEST.value()).build());
                }

            } else {


                response.set(AuthEntityResponse.builder().message(String.format("Account with the email %s is not " +
                        "active ", email)).statusCode(HttpStatus.BAD_REQUEST.value()).build());

            }
        }, () -> {
            audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE, AuditEventStatus.FAILED, null, "Updating user password attempt failed for invalid user:", email);
            throw new UserNotFoundException(String.format("Account with the email %s not found ", email));
        });

        return response.get();
    }

    public AuthEntityResponse updateUserRole(@NonNull String email, @NonNull Long roleId) throws RuntimeException {
        AuthEntityResponse response = new AuthEntityResponse();
        String adminEmail =
                ((User) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getEmail();
        log.warn("Admin email {}", adminEmail);
        var user = userRepository.findByEmail(email);
        log.warn("User is .......:::::::{}", user);

        roleConfigRepository.findById(roleId).ifPresentOrElse((roleConfig -> {
            if (roleConfig.getStatus() == 0) {
                response.setMessage("You cannot assign a locked role");
                return;
            }
            user.ifPresentOrElse((userEnt -> {
//                String oldRole = userRole.getRole().getName();
//                userRoleRepository.updateUserRole(roleId, userRole.getUser().getId());


                if (userEnt.getEmail().trim().toLowerCase().equals(adminEmail.toLowerCase().trim())) {
                          audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE, AuditEventStatus.FAILED, null, "Failed attempt to update own role for user: ", email);
                    throw new RuntimeException("You cannot re-assign yourself a role");
                }

                userEnt.setRoleConfig(roleConfig);
                userRepository.save(userEnt);
                try {
//                    String newRole = userRoleRepository.findById(roleId).get().getRole().getName();
//                    User userToSave = userRepository.findByEmail(email).get();

                    Map<String, Object> changes = Map.of(
                            "role", Map.of("from", userEnt.getRoleConfig().getName(), "to", roleConfig.getName())
                    );
                    userEnt.setRoleConfig(roleConfig);
                    userRepository.save(userEnt);

                    audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE, AuditEventStatus.SUCCESS, changes, "Updating user role for user:", user.get().getEmail());
                } catch (Exception ignored) {
                } finally {
                    response.setMessage("User role updated successfully");
                    response.setStatusCode(201);
                }

            }), () -> {
                response.setMessage("User not present");
                response.setStatusCode(404);
            });
        }), () -> {
            response.setMessage("Role not found");
            response.setStatusCode(404);

            audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE, AuditEventStatus.FAILED, null, "Updating user role attempt failed for user ", email, " with invalid role Id:", String.valueOf(roleId));
            throw new UserNotFoundException("Role not found");
        });

        return response;
    }


    public UsersResponse getAllUsers() {
        AtomicReference<UsersResponse> response = new AtomicReference<>();

        List<UserData> usersResponse = new ArrayList<>();
        List<User> users = this.userRepository.findAll();

        if (!users.isEmpty()) {
            users.forEach(user -> {
                UserData userData = UserData.builder()
                        .id(user.getId())
                        .firstName(user.getFirstName())
                        .lastName(user.getLastName())
                        .email(user.getEmail())
                        .roles(userRoleMapper(user.getRoleConfig()))
                        .status(user.getStatus())
                        .creationDate(user.getCreationDate())
                        .updateDate(user.getUpdateDate())
                        .isLoggedIn(user.getIsLoggedIn())
                        .build();

//             UserRoleData roles = null;
//
//                List<UserRole> userRoles = this.userRoleRepository.findAllByUser(user);
//                if (userRoles != null && !userRoles.isEmpty()) {
//                    userRoles.forEach(userRole -> {
//                        UserRoleData userRoleData = UserRoleData.builder()
//                                .name(userRole.getRole().getName())
//                                .build();

//                        List<RoleAccessRights> accessRights = new ArrayList<>();
//                        if (userRole.getRole().getStatus() != null && !userRole.getRole().getAccessRights().isEmpty()) {
//                            userRole.getRole().getAccessRights().forEach(accessRight -> {
//                                accessRights.add(RoleAccessRights.builder().name(accessRight.getName()).accessRights(accessRight).build());
//                            });
//                        }

//                        userRoleData.setPolicyConfiGRequestDTOS(accessRights);

//                        roles.add(userRoleData);
//                        userData.setRoles(userRoleData);
//                    });
//                }
                audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.READ, AuditEventStatus.SUCCESS, null, "User accounts data retrieved successfully");
                usersResponse.add(userData);
            });

            response.set(UsersResponse.builder().status(HttpStatus.OK.value()).message("Users Found").users(usersResponse).build());
        }

        return response.get();
    }
//
//    public UserResponse getUserDetails(@NonNull String email) {
//        AtomicReference<UserResponse> response = new AtomicReference<>();
//
//        this.userRepository.findByEmail(email).ifPresentOrElse(user -> {
//            UserData data = UserData.builder()
//                    .id(user.getId())
//                    .firstName(user.getFirstName())
//                    .lastName(user.getLastName())
//                    .email(user.getEmail())
//                    .status(user.getStatus())
//                    .creationDate(user.getCreationDate())
//                    .updateDate(user.getUpdateDate())
//                    .isLoggedIn(user.getIsLoggedIn())
//                    .hasAcceptedTerms(user.getHasAcceptedTerms())
//                    .firstLogin(user.getFirstLogin())
//                    .build();
//
//            List<UserRoleData> roles = new ArrayList<>();
//
//            List<UserRole> userRoles = this.userRoleRepository.findAllByUser(user);
//
//            if (userRoles != null && !userRoles.isEmpty()) {
//                userRoles.forEach(userRole -> {
//                    UserRoleData userRoleData = UserRoleData.builder()
//                            .name(userRole.getRole().getName())
//                            .build();
//
//                    List<PolicyConfiGRequestDTO> policyConfiGRequestDTOS = new ArrayList<>();
//                    if (userRole.getRole().getStatus() != null) {
//

    /// /                        userRole.getRole().getAccessRights().forEach(accessRight -> {
    /// /                            accessRights.add(RoleAccessRights.builder().name(accessRight.getName()).accessRights(accessRight).build());
    /// /                        });
//                    }
//
//                    policyConfiGRequestDTOS = roleConfigService.getPolicyRoles(user.getRoleConfig());
//
//
//                    userRoleData.setPolicyConfiGRequestDTOS(policyConfiGRequestDTOS);
//
//                    roles.add(userRoleData);
//
//                });
//                data.setRoles(roles);
//            }
//
//            response.set(UserResponse.builder().status(HttpStatus.OK.value()).message("User Details Found").user(data).build());
//        }, () -> {
//
//        });
//
//        return response.get();
//    }
    public UserResponse getUserDetails(@NonNull String email) {

        var user = userRepository.findByEmail(email)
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

//    List<UserRole> userRoles = userRoleRepository.findAllByUser(user);

//    for (UserRole userRole : userRoles) {

        UserRoleData userRoleData = UserRoleData.builder()
                .id(user.getRoleConfig().getId())
                .name(user.getRoleConfig().getName())
                .build();

        List<PolicyConfiGRequestDTO> policies =
                roleConfigService.getPolicyRoles(user.getRoleConfig());

        userRoleData.setPolicyConfiGRequestDTOS(policies);

        roles.add(userRoleData);
//    }

        data.setRoles(userRoleData);

        return UserResponse.builder()
                .status(HttpStatus.OK.value())
                .message("User Details Found")
                .user(data)
                .build();
    }

    public UsersResponse getUsersByStatus(@org.springframework.lang.NonNull String status) {
        AtomicReference<UsersResponse> response = new AtomicReference<>();

        List<UserData> usersResponse = new ArrayList<>();
        List<User> users = this.userRepository.findByStatus(status);

        if (users != null && !users.isEmpty()) {
            users.forEach(user -> {
                UserData userData = UserData.builder()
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

//                List<UserRoleData> roles = new ArrayList<>();
//
//                List<UserRole> userRoles = this.userRoleRepository.findAllByUser(user);
//                if (userRoles != null && !userRoles.isEmpty()) {
//                    userRoles.forEach(userRole -> {
//                        UserRoleData userRoleData = UserRoleData.builder()
//                                .name(userRole.getRole().getName())
//                                .build();
//
//                        List<RoleAccessRights> accessRights = new ArrayList<>();
//                        if (userRole.getRole().getStatus() != null && !userRole.getRole().getAccessRights().isEmpty()) {
////                            userRole.getRole().getAccessRights().forEach(accessRight -> {
////                                accessRights.add(RoleAccessRights.builder().name(accessRight.getName()).accessRights(accessRight).build());
////                            });
//                        }

//                        userRoleData.setAccessRights(accessRights);
//
//                        roles.add(userRoleData);
//
//                        userData.setRoles(userRoleData);
//                    });
//                }

                usersResponse.add(userData);
            });
            audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.READ, AuditEventStatus.SUCCESS, null, "User accounts data retrieved successfully (status: " + status + ")");
            response.set(UsersResponse.builder().status(HttpStatus.OK.value()).message("Users Found").users(usersResponse).build());
        }

        return response.get();
    }

    public Boolean adminResetPassword(String email) throws MakerCheckerFailException, MailServiceException {
        String adminEmail =
                ((User) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getEmail();

        if (adminEmail.equalsIgnoreCase(email.trim())) {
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
                    mailService.sendEmail(email ,NotificationType.PASSWORD_RESET,NotificationType.PASSWORD_RESET.getSubject() + password, true);
                } catch (MailServiceException e) {
                    audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE, AuditEventStatus.FAILED, null, "User password reset interrupted; mail service error while sending credentials to: " + email);
                    throw new MailServiceException("Unable to complete user password reset. The system encountered an issue while sending the credentials notification email.");
                } catch (MessagingException e) {
                    throw new RuntimeException(e);
                }
            userRepository.save(user);
            audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE, AuditEventStatus.SUCCESS, null, "Resetting password for user: ", user.getEmail());
            return true;
        } else {
            audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.UPDATE, AuditEventStatus.FAILED, null, "User password reset failed; invalid user account with email: " + email);
            return false;
        }
    }

    public LoginResponse otp(OtpRequest otp, HttpServletResponse httpServletResponse, HttpServletRequest httpServletRequest) throws MaximumRetriesException {
        String otpEmail = otp.getEmail();
        AtomicReference<LoginResponse> response = new AtomicReference<>();
        UserData userData = getUserDetails(otpEmail).getUser();
        Boolean tokenIsValid = this.otpService.validateOtp(otpEmail, otp.getOtp());
        String refreshToken = "";
        if (tokenIsValid) {

            String accessToken = jwtUtils.generateJwtAccessToken(userData, true);
            refreshToken = jwtUtils.generateJwtRefreshToken(userData);
            otpService.saveToken(userData.getEmail(), accessToken, refreshToken);

            //update last login
            User user = userRepository.findByEmail(otp.getEmail()).orElseThrow(() -> {
                audit.log(
                        SYSTEM_MODULES.AUTHENTICATION,
                        AuditEventType.LOGIN,
                        AuditEventStatus.FAILED,
                        null,
                        "Login attempt failed; account not found for user: ", otpEmail
                );

                throw new UserNotFoundException("Something went wrong. Please wait and try again.");
            });

            if (!user.getHasAcceptedTerms()) {
                audit.log(
                        "AUTHENTICATION",
                        AuditEventType.LOGIN,
                        AuditEventStatus.FAILED,
                        null,
                        "Login attempt failed; user has not accepted terms and conditions: ", otpEmail
                );

                throw new TermsNotAcceptedException();
            }

            user.setLastLogin(new Timestamp(System.currentTimeMillis()));
            user.setIsLoggedIn(1);
            var deviceId = setDeviceId();


            LoginData authResponse = LoginData.builder()
                    .token(accessToken)
                    .refreshToken(refreshToken)
                    .id(userData.getId())
                    .firstName(userData.getFirstName())
                    .lastName(userData.getLastName())
                    .email(userData.getEmail())
                    .firstLogin(userData.getFirstLogin())
                    .hasAcceptedTerms(userData.getHasAcceptedTerms())
                    .roles(userData.getRoles())
                    .build();
            response.set(LoginResponse.builder().status(HttpStatus.OK.value()).message("Login successful").user(authResponse).build());
            audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.SUCCESS, null, "User logged in successfully");
            if (httpServletRequest.getCookies() == null) {
                setCookies(httpServletResponse, "deviceId", deviceId);
                user.setDeviceId(deviceId);

            }

            userRepository.save(user);


        } else {
            audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.FAILED, null, "Login attempt failed for user: ", otpEmail, " invalid OTP");
            throw new ResourceValidationException("Invalid OTP please resend or try to login in again");
        }
        return response.get();
    }

    public AuthResponse refreshToken(String refreshToken) throws MaximumRetriesException {

        if (ObjectUtils.isEmpty(refreshToken)) {
            throw new TokenValidationException("Session expired, Please logout and login back in");
        }

        // Add validation that token exists in DB BEFORE using it
        if (!jwtUtils.validateJwtAccessToken(refreshToken, "Refresh")) {
            throw new TokenValidationException("Session expired, Please logout and login back in");
        }

        String email = jwtUtils.getUserNameFromJwtToken(refreshToken);
        UserData userData = getUserDetails(email).getUser();
        String accessToken = jwtUtils.generateJwtAccessToken(userData, true);
        String newRefreshToken = jwtUtils.generateJwtRefreshToken(userData);

        otpService.saveToken(email, accessToken, newRefreshToken);

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(newRefreshToken)
                .build();
    }

    public void adminKickOut(String email) throws RuntimeException {
        Optional<User> userOpt = this.userRepository.findByEmail(email);
        String adminEmail =
                ((UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUsername();
        if (userOpt.isPresent()) {
            User user = userOpt.get();

            if (user.getEmail().trim().toLowerCase().equals(adminEmail.toLowerCase().trim())) {
                throw new ForbiddenOperationException("You cannot kick yourself out of the system");
            }

            if (user.getIsLoggedIn() == 0) {
                throw new ForbiddenOperationException("User is not logged in");
            } else {
                user.setIsLoggedIn(0);
                otpService.invalidateAllOtps(email);
                otpService.deletePreviousTokens(email);
                userRepository.save(user);
                audit.log(SYSTEM_MODULES.USER_ACCOUNTS, AuditEventType.LOGOUT, AuditEventStatus.FAILED, null, "Kicking user:", user.getEmail(), "out of the system");
            }
        } else {
            audit.log(
                    SYSTEM_MODULES.AUTHENTICATION,
                    AuditEventType.LOGIN,
                    AuditEventStatus.FAILED,
                    null,
                    "Admin kickout attempt failed; account not found for user: ", email
            );
            throw new UserNotFoundException("User not found");
        }
    }

    public String resendOtp(String email) throws MailServiceException {
        UserData userData = getUserDetails(email).getUser();

        String jwt = jwtUtils.generateJwtAccessToken(userData, false);
        String otp = otpService.generateOTP(userData.getEmail(), jwt);
        log.info("Your OTP is: {}", otp);

//        if (production)
            try {
                this.mailService.sendEmail(email,  NotificationType.LOGIN_OTP,NotificationType.LOGIN_OTP.getSubject() + otp,true);
            } catch (MailServiceException e) {
                audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.FAILED, null, "Failed to send OTP email to user", email);
                throw new MailServiceException("Something went wrong. Please wait and try again");
            } catch (MessagingException e) {
                throw new RuntimeException(e);
            }
        audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.SUCCESS, null, "Requesting a new OTP for user: ", email);
        return jwt;

    }

    public void logOut(String refreshToken) {
        String email = jwtUtils.getUserNameFromJwtToken(refreshToken);

        Optional<User> userOpt = userRepository.findByEmail(email);
        String userEmail = "";

        if (userOpt.isPresent()) {
            userEmail = userOpt.get().getEmail();
            User user = userOpt.get();
            user.setIsLoggedIn(0);
            userRepository.save(user);
        }

        audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGOUT, AuditEventStatus.SUCCESS, null, "Login out user: ", userEmail);
        this.otpService.deletePreviousTokens(email);

    }

    public void acceptTerms() {
        UserDetails userDetails = (UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        Optional<User> user = userRepository.findByEmail(userDetails.getUsername());
        String email = userDetails.getUsername();

        if (user.isPresent()) {
            user.get().setHasAcceptedTerms(true);
            audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.SUCCESS, null, "Accepting system terms user: ", email);
            userRepository.save(user.get());
        } else {
            audit.log(SYSTEM_MODULES.AUTHENTICATION, AuditEventType.LOGIN, AuditEventStatus.FAILED, null, "Failed attempt: accepting system terms user: ", email);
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
        var user = userRepository.findByEmail(passweordForgotRequest.email()).orElseThrow(() -> new UserNotFoundException("User not found"));
        var otpvalue = otpService.generateOTP(user.getEmail());
        mailService.sendEmail(user.getEmail(), NotificationType.PASSWORD_FORGOT_REQUEST, NotificationType.PASSWORD_FORGOT_REQUEST.getSubject() + otpvalue, true);

        return "Otp sent to your email";
    }


    public void confirmForgotPassword(ConfirmForgotPasswordRequestDto confirmForgotPasswordRequestDto) {
        var user = userRepository.findByEmail(confirmForgotPasswordRequestDto.email()).orElseThrow(() -> new UserNotFoundException("User not found"));

        if (otpService.validateOtp(confirmForgotPasswordRequestDto.email(), confirmForgotPasswordRequestDto.otp())) {
            var passwordHistory = user.getPasswords();
//            user.setOtp("");
            UserPassword userPassword = new UserPassword();
            userPassword.setPassword(passwordUtil.encode(confirmForgotPasswordRequestDto.newPassword()));
            List<UserPassword> userPasswords = new ArrayList<>();
            userPasswords.add(userPassword);

            user.setPasswords(userPasswords);
//            passwordHistory.add(new UserPassword(user.getId(),
//                    passwordUtil.encode(confirmForgotPasswordRequestDto.newPassword()),
//                           new Timestamp( System.currentTimeMillis()),false));
            userRepository.save(user);
        }
    }



    public UserData getUserById(Long id) {
        var user = userRepository.findById(id).orElseThrow(() -> new UserNotFoundException("User not found"));
        var userRoles = user.getRoleConfig();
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
                .name(roleConfig.getName())
                .policyConfiGRequestDTOS(roleConfigService.getPolicyRoles(roleConfig))
//                .accessRights(userRole.getRole().getAccessRights().stream().map(this::toRoleAccessRights).toList())
                .build();
    }

    private RoleAccessRights toRoleAccessRights(AccessRight accessRight) {
        return RoleAccessRights.builder()
                .name(accessRight.getName())
                .accessRights(accessRight)
                .category(accessRight.getCategory())
                .subCategory(accessRight.getSubCategory())
                .build();

    }

}
