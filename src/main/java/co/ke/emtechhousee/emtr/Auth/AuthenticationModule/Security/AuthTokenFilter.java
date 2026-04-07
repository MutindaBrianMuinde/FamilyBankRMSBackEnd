package co.ke.emtechhousee.emtr.Auth.AuthenticationModule.Security;

import co.ke.emtechhousee.emtr.Auth.Data.User.UserData;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigService;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.annotation.CustomAuthenticationToken;
import co.ke.emtechhousee.emtr.Auth.exceptions.TokenValidationException;
import co.ke.emtechhousee.emtr.Auth.policies.PoliciesService;
import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyRole;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyRoleRepository;
import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.HttpInterceptor.EntityRequestContext;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
public class AuthTokenFilter extends OncePerRequestFilter {
    private static final Logger logger = LoggerFactory.getLogger(AuthTokenFilter.class);
    @Value("${spring.application.files.logs.user}")
    private String userLogs;
    @Autowired
    private JwtUtils jwtUtils;
    @Autowired
    private Clientinformation clientinformation;
    @Autowired
    private UserRepository usersRepository;
    @Autowired
    private UserService userService;
    @Autowired
    private RoleConfigService roleConfigService;
    @Autowired
    private PoliciesService policiesService;
    @Autowired
    private PolicyRoleRepository policyRoleRepository;

//    @Override
//    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
//            throws ServletException, IOException {
//        log.error("request {} ", request.toString());
//        try {
//            log.info("-------------------------------Authentication Entry");
//            String accessToken = request.getHeader("Authorization");
//
//            log.info("[1]:: {} {}", request.getRequestURI(), request.getMethod());
//            if (!Objects.isNull(accessToken)) {
//                accessToken = accessToken.replaceAll("Bearer ", "");
//            }
//
//            EntityRequestContext.setCurrentEntityId(request.getHeader("entityId"));
//
//            // Bypass authentication for specific endpoints
//            if (request.getRequestURI().matches("/api/v1/authentication/(logout|refresh|resend-otp|validate-token|forgot-password|confirm-forgot-password)")
//                    || request.getRequestURI().matches("/auth/(signin|signup)")
//
//                    || request.getRequestURI().matches("/swagger-ui/.*")) {
//                if (request.getRequestURI().matches("/auth/(signin|signup)") || request.getRequestURI().matches("/swagger-ui/.*")) {
//                    UserRequestContext.setCurrentUser("Guest");
//                    EntityRequestContext.setCurrentEntityId("001");
//                }
//                filterChain.doFilter(request, response); // Proceed without token validation
//                return;
//            }
//
//            String jwt = accessToken;
//            clientinformation.getClientInformation(request);
//
//            try {
//                if (jwt != null && jwtUtils.validateJwtAccessToken(jwt, "Access")) {
//                    String email = jwtUtils.getUserNameFromJwtToken(jwt);
//                    Map<String, Object> jwtHeaders = jwtUtils.getHeadersFromJwtToken(jwt);
//                    Optional<User> user = usersRepository.findByEmail(email);
//
//                    UserRequestContext.setCurrentUser(email);
//                    if (user.isPresent() && (
//                            (user.get().getFirstLogin() == 0 && user.get().getHasAcceptedTerms())
//                                    || ((user.get().getFirstLogin() == 1 || !user.get().getHasAcceptedTerms())
//                                    && request.getRequestURI().matches("/api/v1/authentication/(update-password|otp|resend-otp|forgot-password|confirm-forgot-password)|/users/accept-terms")
//                            )
//                    )) {
//
//                        Boolean isOtpAuthenticated = (Boolean) jwtHeaders.get("otpAuthenticated");
//                        if (isOtpAuthenticated || request.getRequestURI().matches("/api/v1/authentication/(otp|resend-otp)|/users/accept-terms")) {
//                            UserRequestContext.setCurrentUser(email);
//                            EntityRequestContext.setCurrentEntityId(String.valueOf(user.get().getId()));
//
//                            UserData userData = userService.getUserDetails(email).getUser();
//
//                            setCustomAuthentication(user.orElse(null));
//
//                        } else {
//                            SecurityContextHolder.clearContext();
//                        }
//                    } else {
////                        SecurityContextHolder.clearContext();
//                    }
//                }
//            } catch (TokenValidationException e) {
//                e.printStackTrace();
//                handleTokenException(response, e);
//                return;
//            }
//        } catch (Exception e) {
//            SecurityContextHolder.clearContext();
//            handleGeneralException(response, e);
//            return;
//        } finally {
//            try {
//                getLogs(request);
//            } catch (Exception ignored) {
//            }
//        }
//        filterChain.doFilter(request, response);
//    }


@Override
protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
        throws ServletException, IOException {
    log.error("request {} ", request.toString());
    try {
        log.info("-------------------------------Authentication Entry");
        String accessToken = request.getHeader("Authorization");

        log.info("[1]:: {} {}", request.getRequestURI(), request.getMethod());
        if (!Objects.isNull(accessToken)) {
            accessToken = accessToken.replaceAll("Bearer ", "");
        }

        EntityRequestContext.setCurrentEntityId(request.getHeader("entityId"));

        /// Bypass authentication for specific endpoints
        if (request.getRequestURI().matches("/api/v1/authentication/(login|logout|refresh|resend-otp|validate-token|forgot-password|confirm-forgot-password|otp|update-password)")
                || request.getRequestURI().matches("/auth/(signin|signup)")
                || request.getRequestURI().matches("/swagger-ui/.*")
                || request.getRequestURI().matches("/v3/api-docs.*")
                || request.getRequestURI().matches("/api/v1/imt/settle/.*")
                || request.getRequestURI().matches("/api/v1/imt/report/.*")) {

            if (request.getRequestURI().matches("/auth/(signin|signup)")
                    || request.getRequestURI().matches("/swagger-ui/.*")
                    || request.getRequestURI().matches("/api/v1/authentication/login")) {
                UserRequestContext.setCurrentUser("Guest");
                EntityRequestContext.setCurrentEntityId("001");
            }
            filterChain.doFilter(request, response);
            return;
        }
        String jwt = accessToken;
        clientinformation.getClientInformation(request);

        try {
            if (jwt != null && jwtUtils.validateJwtAccessToken(jwt, "Access")) {
                String email = jwtUtils.getUserNameFromJwtToken(jwt);
                Map<String, Object> jwtHeaders = jwtUtils.getHeadersFromJwtToken(jwt);
                Optional<User> user = usersRepository.findByEmail(email);

                UserRequestContext.setCurrentUser(email);
                if (user.isPresent() && (
                        (user.get().getFirstLogin() == 0 && user.get().getHasAcceptedTerms())
                                || ((user.get().getFirstLogin() == 1 || !user.get().getHasAcceptedTerms())
                                && request.getRequestURI().matches("/api/v1/authentication/(update-password|otp|resend-otp|forgot-password|confirm-forgot-password)|/users/accept-terms")
                        )
                )) {
                    Boolean isOtpAuthenticated = (Boolean) jwtHeaders.get("otpAuthenticated");
                    if (isOtpAuthenticated || request.getRequestURI().matches("/api/v1/authentication/(otp|resend-otp)|/users/accept-terms")) {
                        UserRequestContext.setCurrentUser(email);
                        EntityRequestContext.setCurrentEntityId(String.valueOf(user.get().getId()));

                        // ✅ FIXED: removed dead userData fetch, using user.get() directly
                        setCustomAuthentication(user.get());

                    } else {
                        SecurityContextHolder.clearContext(); // ✅ FIXED: was commented out
                    }
                } else {
                    SecurityContextHolder.clearContext(); // ✅ FIXED: was commented out
                }
            }else {
                handleTokenException(response, new TokenValidationException("Invalid token"));
                return;
            }
        } catch (TokenValidationException e) {
            e.printStackTrace();
            handleTokenException(response, e);
            return;
        }
    } catch (Exception e) {
        SecurityContextHolder.clearContext();
        handleGeneralException(response, e);
        return;
    } finally {
        try {
            getLogs(request);
        } catch (Exception ignored) {
        }
    }
    filterChain.doFilter(request, response);
}

    private void handleTokenException(HttpServletResponse response, TokenValidationException e)
            throws IOException {
        SecurityContextHolder.clearContext();

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType("application/json");

        ObjectMapper mapper = new ObjectMapper();
        response.getWriter().write(mapper.writeValueAsString(
                EntityResponse.builder()
                        .statusCode(HttpStatus.UNAUTHORIZED.value())
                        .message(e.getMessage())
                        .build()
        ));
    }

    private void handleGeneralException(HttpServletResponse response, Exception e)
            throws IOException {
        log.error("Unexpected error in authentication filter: {}", e.getMessage());
        SecurityContextHolder.clearContext();

        response.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
        response.setContentType("application/json");

        ObjectMapper mapper = new ObjectMapper();
        response.getWriter().write(mapper.writeValueAsString(
                EntityResponse.builder()
                        .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                        .message("Internal server error")
                        .build()
        ));
    }

//    public void getLogs(HttpServletRequest request) {
//        String currentUserDetails = null;
//
//        try {
//            currentUserDetails =
//                    ((User) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getEmail();
//        } catch (Exception e) {
//            e.printStackTrace();
//            log.info("[2]:: Error is: {}", e.getMessage());
//        }
//
//        if (currentUserDetails == null || currentUserDetails.trim().isEmpty()) {
//            currentUserDetails = "guest";
//        }
//        log.info("Remote user is: {}", request.getRemoteHost());
//        String finalCurrentUserDetails = currentUserDetails;
//        usersRepository.findByEmail(currentUserDetails).ifPresentOrElse(user ->
//                        log.info("-------------------------------Saved " + maskLastHalf(user.getFirstName()) + " " + maskLastHalf(user.getLastName()) + " request logs"),
//                () -> log.info("-------------------------------Saved " + ("guest".equals(finalCurrentUserDetails) ? finalCurrentUserDetails : maskLastHalf(finalCurrentUserDetails)) + " request logs")
//        );
//        String method = request.getMethod();
//        String uri = request.getRequestURI();
//        String queryString = request.getQueryString();
//        String protocol = request.getProtocol();
//        String remoteAddr = request.getRemoteAddr();
//        int remotePort = request.getRemotePort();
//        String userAgent = request.getHeader("User-Agent");
//        LocalDateTime now = LocalDateTime.now();
//        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
//        String fileName = currentUserDetails.toLowerCase() + "_" + now.format(formatter) + "_requests.log";
//        Path path = Path.of(Paths.get(userLogs) + "/" + fileName);
//        try {
//            if (Files.exists(path)) {
//                FileWriter writer = new FileWriter(path.toFile(), true); // true flag to append
//                writer.write("\n" + "method: " + method + " uri: " + uri + " queryString: " + queryString + " " +
//                        "protocol: " + protocol + " remoteAddr: " + remoteAddr + " " + " remotePort: " + remotePort + " userAgent: " + userAgent);
//                writer.close();
//            } else {
//                FileWriter writer = new FileWriter(path.toFile());
//                writer.write("method: " + method + " uri: " + uri + " queryString: " + queryString + " protocol: " + protocol + " remoteAddr: " + remoteAddr + " " + " remotePort: " + remotePort + " userAgent: " + userAgent);
//                writer.close();
//            }
//        } catch (IOException e) {
//            e.printStackTrace();
//        }
//    }
public void getLogs(HttpServletRequest request) {
    String currentUserDetails = null;

    try {
        currentUserDetails =
                ((User) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getEmail();
    } catch (Exception e) {
        // ✅ FIXED: use log.error instead of printStackTrace + log.info
        log.error("[2]:: Error retrieving user from security context: {}", e.getMessage());
    }

    if (currentUserDetails == null || currentUserDetails.trim().isEmpty()) {
        currentUserDetails = "guest";
    }

    log.info("Remote user is: {}", request.getRemoteHost());
    String finalCurrentUserDetails = currentUserDetails;
    usersRepository.findByEmail(currentUserDetails).ifPresentOrElse(user ->
                    log.info("-------------------------------Saved " + maskLastHalf(user.getFirstName()) + " " + maskLastHalf(user.getLastName()) + " request logs"),
            () -> log.info("-------------------------------Saved " + ("guest".equals(finalCurrentUserDetails) ? finalCurrentUserDetails : maskLastHalf(finalCurrentUserDetails)) + " request logs")
    );

    String method = request.getMethod();
    String uri = request.getRequestURI();
    String queryString = request.getQueryString();
    String protocol = request.getProtocol();
    String remoteAddr = request.getRemoteAddr();
    int remotePort = request.getRemotePort();
    String userAgent = request.getHeader("User-Agent");
    LocalDateTime now = LocalDateTime.now();
    DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    String fileName = currentUserDetails.toLowerCase() + "_" + now.format(formatter) + "_requests.log";
    Path path = Path.of(Paths.get(userLogs) + "/" + fileName);

    try {
        if (Files.exists(path)) {
            FileWriter writer = new FileWriter(path.toFile(), true);
            writer.write("\n" + "method: " + method + " uri: " + uri + " queryString: " + queryString + " " +
                    "protocol: " + protocol + " remoteAddr: " + remoteAddr + " " + " remotePort: " + remotePort + " userAgent: " + userAgent);
            writer.close();
        } else {
            FileWriter writer = new FileWriter(path.toFile());
            writer.write("method: " + method + " uri: " + uri + " queryString: " + queryString + " protocol: " + protocol + " remoteAddr: " + remoteAddr + " " + " remotePort: " + remotePort + " userAgent: " + userAgent);
            writer.close();
        }
    } catch (IOException e) {
        // ✅ FIXED: use log.error instead of printStackTrace
        log.error("Failed to write request log to file {}: {}", path, e.getMessage());
    }
}
    private String maskLastHalf(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }

        int length = input.length();
        int charactersToMask = length / 2;

        if (charactersToMask == 0) { // If length is 1
            return input;
        }

        int startMaskingAt = length - charactersToMask;

        StringBuilder result = new StringBuilder(input);

        for (int i = startMaskingAt; i < length; i++) {
            result.setCharAt(i, '*');
        }

        return result.toString();
    }

    private void setCustomAuthentication(User user) {

//        UserDetails userDetails = dataToUserDetails(user);

        RoleConfig role = user.getRoleConfig();

        if (role == null) {
            SecurityContextHolder.clearContext();
            return;
        }

        // 1️⃣ Get all policies linked to role
        List<PolicyRole> policyRoles =
                policyRoleRepository.findAllByRoleConfig_Id(role.getId());

        List<Long> policyIds = policyRoles.stream()
                .map(pr -> pr.getPoliciesConfig().getId())
                .toList();

        if (policyIds.isEmpty()) {
            log.error("User wont hit any authenticated resource without a configPolicy");
//            throw new IllegalArgumentException("Policy Id cannot be empty for authenticated resoures");
            SecurityContextHolder.clearContext();

            //to be strictly removed used to do system config on bootup with swagger
            List<SimpleGrantedAuthority> authorities = List.of(
                    new SimpleGrantedAuthority("ROLE_GUEST")
            );

            Map<String, List<String>> modulePermissionsMap = Map.of(); // empty map

            CustomAuthenticationToken authentication =
                    new CustomAuthenticationToken(
                            user,
                            null,
                            authorities,
                            List.of(), // empty policyIds
                            modulePermissionsMap
                    );

            SecurityContextHolder.getContext().setAuthentication(authentication);

            return;
        }

        // Get permissions once
        List<Permissions> permissions =
                policiesService.getPermissionsByPoliciesIds(policyIds);

        // 3️⃣ Build authorities
        List<SimpleGrantedAuthority> authorities = permissions.stream()
                .map(p -> new SimpleGrantedAuthority(p.getPermissionName()))
                .distinct()
                .toList();

        //  Build module → permissions map using your optimized method
        Map<String, List<String>> modulePermissionsMap =
                policiesService.getModulePermissionsMap(policyIds, permissions);
        CustomAuthenticationToken authentication =
                new CustomAuthenticationToken(
                        user,
                        null,
                        authorities,
                        policyIds,
                        modulePermissionsMap
                );
//        authentication.setAuthenticated(true);

        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}