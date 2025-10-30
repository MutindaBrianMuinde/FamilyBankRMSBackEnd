package co.ke.emtechhousee.emtr.Auth.User;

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
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigRepository;
import co.ke.emtechhousee.emtr.Auth.User.Request.OtpRequest;
import co.ke.emtechhousee.emtr.Auth.User.Response.AuthResponse;
import co.ke.emtechhousee.emtr.Auth.UserPasswords.UserPassword;
import co.ke.emtechhousee.emtr.Auth.UserRole.UserRole;
import co.ke.emtechhousee.emtr.Auth.UserRole.UserRoleRepository;
import co.ke.emtechhousee.emtr.Auth.Utilities.PasswordGenerator;
import co.ke.emtechhousee.emtr.Auth.Utilities.PasswordUtil;
import co.ke.emtechhousee.emtr.Auth.exceptions.TokenValidationException;
import co.ke.emtechhousee.emtr.AuthenticationModule.Security.JwtUtils;
import co.ke.emtechhousee.emtr.CustomerExceptions.MailServiceException;
import co.ke.emtechhousee.emtr.CustomerExceptions.MakerCheckerFailException;
import co.ke.emtechhousee.emtr.CustomerExceptions.MaximumRetriesException;
import co.ke.emtechhousee.emtr.MailComponent.MailService;
import jakarta.annotation.PostConstruct;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.util.ObjectUtils;

import java.sql.Timestamp;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class UserService {
    private final UserRepository userRepository;

    private final RoleConfigRepository roleConfigRepository;

    private final UserRoleRepository userRoleRepository;

    private final PasswordUtil passwordUtil;

    private final JwtUtils jwtUtils;
    private final PasswordGenerator passwordGenerator = new PasswordGenerator();
    private final OtpService otpService;
    private final AuditTrailProvider audit;

    private final MailService mailService;
    @Value("${production}")
    private boolean production;

    public List<RoleConfig> validateUser(@NonNull String email) {
        List<RoleConfig> roles = new ArrayList<>();

        this.userRepository.findByEmail(email.trim()).ifPresent(user -> {
            if (Objects.equals(user.getStatus(), "Active")) {
                roles.addAll(this.userRoles(user, true));
            }
        });

        return roles;
    }

    public Optional<User> getLoggedInUser(String email) {
        return this.userRepository.findByEmail(email);
    }

    public List<RoleConfig> userRoles(@org.springframework.lang.NonNull User user, boolean activeOnly) {
        if (activeOnly) {
            return this.userRoleRepository.findAllByUser(user).stream().map(UserRole::getRole).collect(Collectors.toList());
        } else {
            return this.userRoleRepository.findAllByUserAndStatus(user, 1).stream().map(UserRole::getRole).collect(Collectors.toList());
        }
    }

    public InitialLoginResponse authenticateUser(@NonNull String email, @NonNull String password) {
        try {
            AtomicReference<InitialLoginResponse> response = new AtomicReference<>();

            userRepository.findByEmail(email.trim()).ifPresentOrElse(user -> {
                if (Objects.equals(user.getStatus(), "Active")) {
                    if (!otpService.validateLoginRetries(email)) {
                        updateUserStatus(email, "Locked");
                        response.set(InitialLoginResponse.builder().status(HttpStatus.FORBIDDEN.value()).message("Maximum login " +
                                                                                                                 "retries have been reached. Your account has been locked. Contact your system admin").build());
                        return;
                    }

                    Calendar lastLogin = Calendar.getInstance();
                    lastLogin.setTime(user.getLastLogin());
                    Calendar now = Calendar.getInstance();
                    now.setTime(new Date());

                    lastLogin.add(Calendar.MINUTE, 10);

                    if (user.getIsLoggedIn() == 1 && lastLogin.after(now)) {
                        response.set(InitialLoginResponse.builder().status(HttpStatus.FORBIDDEN.value()).message("User cannot " +
                                                                                                                 "login to have more than one session").build());
                        audit.log("AUTHENTICATION", "Attempted multiple session login for user: ", email);
                        return;
                    }

                    if (passwordUtil.matches(password.trim(),
                            user.getPasswords().get(user.getPasswords().size() - 1).getPassword())) {

                        UserData userData = getUserDetails(user.getEmail()).getUser();

                        if (user.getEmail().equalsIgnoreCase("no-reply@equitybank.co.ke") && user.getFirstLogin() == 0) {
                            response.set(InitialLoginResponse.builder().status(HttpStatus.UNAUTHORIZED.value()).message("Account" +
                                                                                                                        " Is Deactivated").build());
                            return;
                        }

                        String token = jwtUtils.generateJwtAccessToken(userData, false);
                        String otp = this.otpService.generateOTP(userData.getEmail(), token);
                        log.info("Otp is: {}", otp);
                        try {
                            if (production) mailService.sendEmail(userData.getEmail(), "Your OTP is: " + otp, "OTP");
                            response.set(InitialLoginResponse.builder().status(HttpStatus.OK.value()).message("Login successful").token(token).hasAcceptedTerms(userData.getHasAcceptedTerms()).build());
                        } catch (MailServiceException e) {
                            e.printStackTrace();
                            response.set(InitialLoginResponse.builder().status(HttpStatus.SERVICE_UNAVAILABLE.value()).message(e.getMessage()).build());
                        }
                    } else {
                        //to-do lock user if password is invalid 5 times
                        response.set(InitialLoginResponse.builder().status(HttpStatus.BAD_REQUEST.value()).message("Error").build());
                    }
                } else {
                    response.set(InitialLoginResponse.builder().status(HttpStatus.BAD_REQUEST.value()).message("Account is " +
                                                                                                               "inactive. Please contact your system admin.").build());
                }
            }, () -> {
                response.set(InitialLoginResponse.builder().status(HttpStatus.BAD_REQUEST.value()).message("Error").build());
            });

            return response.get();
        }catch (Exception e){
            e.printStackTrace();
            throw new MailServiceException(e.getMessage());
        }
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


                String password = passwordGenerator.generatePassword();
                System.out.println(password);
                UserPassword userPassword = new UserPassword();
                userPassword.setPassword(passwordUtil.encode(password));
                List<UserPassword> userPasswords = new ArrayList<>();
                userPasswords.add(userPassword);

                user.setPasswords(userPasswords);

                try {
                    if (production) mailService.sendEmail(user.getEmail(),
                            "Your ReconMaster password is: " + password + "  Do not share your password with anyone",
                            "ReconMaster password");

                    user = userRepository.save(user);

                    UserRole usr = new UserRole();
                    usr.setRole(roleConfig);
                    usr.setUser(user);
                    usr.setCreation_date(new Timestamp(new Date().getTime()));
                    usr.setStatus(1);
                    usr.setUpdate_date(new Timestamp(new Date().getTime()));

                    userRoleRepository.save(usr);
                    audit.log("USER ACCOUNTS", "Creating user:", user.getEmail(), "with role", roleConfig.getName());
                    res.set(AuthEntityResponse.builder().message("User created successfully").statusCode(HttpStatus.OK.value()).build());
                } catch (MailServiceException e) {
                    e.printStackTrace();
                    res.set(AuthEntityResponse.builder().message(e.getMessage()).statusCode(HttpStatus.BAD_REQUEST.value()).build());
                }
            } else {
                res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message("Provided " +
                                                                                                        "role is not active").build());
            }
        }, () -> res.set(AuthEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message("Provided " +
                                                                                                         "role is not found").build())));

        return res.get();
    }

    public boolean assignRole(@NonNull User user, @NonNull RoleConfig role, boolean activate) {
        AtomicBoolean res = new AtomicBoolean();

        this.userRepository.findById(user.getId()).ifPresentOrElse(userData -> {
            if (Objects.equals(userData.getStatus(), "Active")) {
                this.roleConfigRepository.findById(role.getId()).ifPresentOrElse(myRole -> {
                    if (myRole.getStatus().compareTo(1) == 0) {
                        userRoleRepository.findByUserAndRole(userData, myRole).ifPresentOrElse(ur -> {
                            AtomicReference<UserRole> userRole = new AtomicReference<>(ur);
                            if (activate) {
                                userRole.get().setStatus(1); /* 1 - activate */
                            } else {
                                userRole.get().setStatus(2); /* 2 - disabled */
                            }

                            userRole.set(this.userRoleRepository.save(userRole.get()));

                            res.set(true);
                        }, () -> {
                            if (activate) {
                                AtomicReference<UserRole> userRole = new AtomicReference<>(new UserRole());
                                userRole.get().setUser(userData);
                                userRole.get().setRole(myRole);
                                userRole.get().setStatus(1);
                                userRole.set(this.userRoleRepository.save(userRole.get()));
                                res.set(true);
                            }
                        });
                    } else {
                        res.set(false);
                    }
                }, () -> {
                    res.set(false);
                });
            } else {
                res.set(false);
            }
        }, () -> {


            res.set(false);
        });

        return res.get();
    }

    public AuthEntityResponse updateUser(@NonNull Long id, @NonNull String firstName, @NonNull String lastName) {
        AtomicReference<AuthEntityResponse> res = new AtomicReference<>();

        userRepository.findById(id).ifPresentOrElse(myUser -> {
            AtomicReference<User> user = new AtomicReference<>(myUser);
            user.get().setFirstName(firstName.trim());
            user.get().setLastName(lastName.trim());

            user.set(this.userRepository.save(user.get()));

            audit.log("USER ACCOUNTS", "Updating user details for user", user.get().getEmail());
            res.set(AuthEntityResponse.builder().message("User details updated successfully !").statusCode(HttpStatus.OK.value()).build());
        }, () -> {
            res.set(AuthEntityResponse.builder().message("User not found !").statusCode(HttpStatus.BAD_REQUEST.value()).build());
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
                    audit.log("USER ACCOUNTS", "Activating user:", user.get().getEmail());
                    otpService.resetAllRetries(email);
                }
                case "Locked" -> audit.log("USER ACCOUNTS", "Locking user:", user.get().getEmail());
                case "Deleted" -> audit.log("USER ACCOUNTS", "Deleting user:", user.get().getEmail());
            }

            response.set(AuthEntityResponse.builder().message("User status updated successfully !").statusCode(HttpStatus.OK.value()).build());
        }, () -> {
            /* todo:: User not found  */
            response.set(AuthEntityResponse.builder().message("User not found").statusCode(HttpStatus.BAD_REQUEST.value()).build());
        });

        return response.get();
    }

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
                    audit.log("USERS ACCOUNT", "Updating own password");
                } else {
                    response.set(AuthEntityResponse.builder().message("The previous  password you provided is " +
                                                                      "incorrect !").statusCode(HttpStatus.BAD_REQUEST.value()).build());
                }

            } else {


                response.set(AuthEntityResponse.builder().message(String.format("Account with the email %s is not " +
                                                                                "active ", email)).statusCode(HttpStatus.BAD_REQUEST.value()).build());

            }
        }, () -> {
            /* todo:: User not found  */
            response.set(AuthEntityResponse.builder().message(String.format("Account with the email %s not found ",
                    email)).statusCode(HttpStatus.BAD_REQUEST.value()).build());
        });

        return response.get();
    }

    public AuthEntityResponse updateUserRole(@NonNull String email, @NonNull Long roleId) throws RuntimeException {
        AuthEntityResponse response = new AuthEntityResponse();
        String adminEmail =
                ((UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUsername();

        roleConfigRepository.findById(roleId).ifPresentOrElse((roleConfig -> {
            if (roleConfig.getStatus() == 0) {
                response.setMessage("You cannot assign a locked role");
                return;
            }
            userRoleRepository.findByUser_Email(email).ifPresentOrElse((userRole -> {
                System.out.println("Previous role was " + userRole.getRole().getName() + " Current is " + roleConfig.getName());
                String oldRole = userRole.getRole().getName();
                userRoleRepository.updateUserRole(roleId, userRole.getUser().getId());

                if (userRole.getUser().getEmail().trim().toLowerCase().equals(adminEmail.toLowerCase().trim())) {
                    audit.log("USER-ACCOUNT", "Attempting to update own role");
                    throw new RuntimeException("You cannot re-assign yourself a role");
                }

                try {
                    String newRole = userRoleRepository.findById(roleId).get().getRole().getName();

                    User user = userRepository.findByEmail(email).get();

                    audit.log("USER ACCOUNTS", "Updating user role for user:", user.getEmail(), "From:", oldRole, "To" +
                                                                                                                  ":", newRole);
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
                        .status(user.getStatus())
                        .creationDate(user.getCreationDate())
                        .updateDate(user.getUpdateDate())
                        .isLoggedIn(user.getIsLoggedIn())
                        .build();

                List<UserRoleData> roles = new ArrayList<>();

                List<UserRole> userRoles = this.userRoleRepository.findAllByUser(user);
                if (userRoles != null && !userRoles.isEmpty()) {
                    userRoles.forEach(userRole -> {
                        UserRoleData userRoleData = UserRoleData.builder()
                                .name(userRole.getRole().getName())
                                .build();

                        List<RoleAccessRights> accessRights = new ArrayList<>();
                        if (userRole.getRole().getStatus() != null && !userRole.getRole().getAccessRights().isEmpty()) {
                            userRole.getRole().getAccessRights().forEach(accessRight -> {
                                accessRights.add(RoleAccessRights.builder().name(accessRight.getName()).accessRights(accessRight).build());
                            });
                        }

                        userRoleData.setAccessRights(accessRights);

                        roles.add(userRoleData);
                        userData.setRoles(roles);
                    });
                }

                usersResponse.add(userData);
            });

            response.set(UsersResponse.builder().status(HttpStatus.OK.value()).message("Users Found").users(usersResponse).build());
        }

        return response.get();
    }

    public UserResponse getUserDetails(@NonNull String email) {
        AtomicReference<UserResponse> response = new AtomicReference<>();

        this.userRepository.findByEmail(email).ifPresentOrElse(user -> {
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

            List<UserRole> userRoles = this.userRoleRepository.findAllByUser(user);

            if (userRoles != null && !userRoles.isEmpty()) {
                userRoles.forEach(userRole -> {
                    UserRoleData userRoleData = UserRoleData.builder()
                            .name(userRole.getRole().getName())
                            .build();

                    List<RoleAccessRights> accessRights = new ArrayList<>();
                    if (userRole.getRole().getStatus() != null && !userRole.getRole().getAccessRights().isEmpty()) {
                        userRole.getRole().getAccessRights().forEach(accessRight -> {
                            accessRights.add(RoleAccessRights.builder().name(accessRight.getName()).accessRights(accessRight).build());
                        });
                    }

                    userRoleData.setAccessRights(accessRights);

                    roles.add(userRoleData);

                });
                data.setRoles(roles);
            }

            response.set(UserResponse.builder().status(HttpStatus.OK.value()).message("User Details Found").user(data).build());
        }, () -> {

        });

        return response.get();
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
                        .build();

                List<UserRoleData> roles = new ArrayList<>();

                List<UserRole> userRoles = this.userRoleRepository.findAllByUser(user);
                if (userRoles != null && !userRoles.isEmpty()) {
                    userRoles.forEach(userRole -> {
                        UserRoleData userRoleData = UserRoleData.builder()
                                .name(userRole.getRole().getName())
                                .build();

                        List<RoleAccessRights> accessRights = new ArrayList<>();
                        if (userRole.getRole().getStatus() != null && !userRole.getRole().getAccessRights().isEmpty()) {
                            userRole.getRole().getAccessRights().forEach(accessRight -> {
                                accessRights.add(RoleAccessRights.builder().name(accessRight.getName()).accessRights(accessRight).build());
                            });
                        }

                        userRoleData.setAccessRights(accessRights);

                        roles.add(userRoleData);

                        userData.setRoles(roles);
                    });
                }

                usersResponse.add(userData);
            });

            response.set(UsersResponse.builder().status(HttpStatus.OK.value()).message("Users Found").users(usersResponse).build());
        }

        return response.get();
    }

    public Boolean adminResetPassword(String email) throws MakerCheckerFailException, MailServiceException {
        String adminEmail =
                ((UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUsername();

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

            audit.log("USERS", "Resetting password for user: ", user.getEmail());
            if (production) mailService.sendEmail(email, "Your email have been reset successfully: Use the following password to to " +
                                         "login: " + password, "Password Reset");
            userRepository.save(user);
            return true;
        } else {
            return false;
        }
    }

    public LoginResponse otp(OtpRequest otp) throws MaximumRetriesException {
        String otpEmail = otp.getEmail();
        AtomicReference<LoginResponse> response = new AtomicReference<>();
        UserData userData = getUserDetails(otpEmail).getUser();
        Boolean tokenIsValid = this.otpService.validateOtp(otpEmail, otp.getOtp());
        String refreshToken = "";
        if (tokenIsValid) {
            audit.log("AUTHENTICATION", "Login in");
            String accessToken = jwtUtils.generateJwtAccessToken(userData, true);
            refreshToken = jwtUtils.generateJwtRefreshToken(userData);
            otpService.saveToken(userData.getEmail(), accessToken, refreshToken);

            //update last login
            User user = userRepository.findByEmail(otp.getEmail()).get();

            if (!user.getHasAcceptedTerms()) {
                System.out.println("Here");
                throw new RuntimeException("Kindly accept terms first");
            }

            user.setLastLogin(new Timestamp(System.currentTimeMillis()));
            user.setIsLoggedIn(1);
            userRepository.save(user);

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
        } else {
            log.warn("Error occurring here");
            audit.log("AUTHENTICATION", "Attempting to input an invalid OTP");
            response.set(LoginResponse.builder().status(HttpStatus.BAD_REQUEST.value()).message("Invalid OTP please resend or try to login in again").build());
        }
        return response.get();
    }

    public AuthResponse refreshToken(String refreshToken) throws MaximumRetriesException {
        try {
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

        } catch (TokenValidationException e) {
            throw e;
        } catch (Exception e) {
            throw new TokenValidationException("Session expired, Please logout and login back in");
        }
    }

    public void adminKickOut(String email) throws RuntimeException {
        Optional<User> userOpt = this.userRepository.findByEmail(email);
        String adminEmail =
                ((UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUsername();
        if (userOpt.isPresent()) {
            User user = userOpt.get();

            if (user.getEmail().trim().toLowerCase().equals(adminEmail.toLowerCase().trim())) {
                throw new RuntimeException("You cannot kick yourself out of the system");
            }

            if (user.getIsLoggedIn() == 0) {
                throw new RuntimeException("User is not logged in");
            } else {
                user.setIsLoggedIn(0);
                otpService.invalidateAllOtps(email);
                otpService.deletePreviousTokens(email);
                userRepository.save(user);
                audit.log("USER-ACCOUNT", "Kicking user:", user.getEmail(), "out of the system");
            }
        } else {
            throw new RuntimeException("User not found");
        }
    }

    public String resendOtp(String email) throws MailServiceException {
        UserData userData = getUserDetails(email).getUser();

        String jwt = jwtUtils.generateJwtAccessToken(userData, false);
        String otp = otpService.generateOTP(userData.getEmail(), jwt);
        log.info("Your OTP is: {}", otp);
        audit.log("AUTHENTICATION", "Requesting a new OTP");
        if (production) this.mailService.sendEmail(email, "Your OTP is: " + otp, "Recon Master OTP");
        return jwt;

    }

    public void logOut(String refreshToken) {
        String email = jwtUtils.getUserNameFromJwtToken(refreshToken);
        audit.log("AUTHENTICATION", "Login out");

        Optional<User> userOpt = userRepository.findByEmail(email);

        if (userOpt.isPresent()) {
            System.out.println("Is present");
            User user = userOpt.get();
            user.setIsLoggedIn(0);
            userRepository.save(user);
        }

        System.out.println("Not present");
        this.otpService.deletePreviousTokens(email);

    }

    public void acceptTerms() {
        UserDetails userDetails = (UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        Optional<User> user = userRepository.findByEmail(userDetails.getUsername());

        if (user.isPresent()) {
            user.get().setHasAcceptedTerms(true);
            userRepository.save(user.get());
        } else {
            throw new RuntimeException("User could not be found");
        }
    }

    @PostConstruct
    private void acceptAuto() {
        userRepository.acceptTerms();
    }
}
