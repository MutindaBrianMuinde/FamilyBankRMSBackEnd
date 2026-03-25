package co.ke.emtechhousee.emtr.Auth.Config.Http;

import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.Auth.Utilities.JWTUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.java.Log;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpRequestResponseHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.logging.Level;

@Log
@Component
public class SecurityContextRepository implements org.springframework.security.web.context.SecurityContextRepository {
    private static String email;
    private final AuthenticationManager authenticationManager;
    private final JWTUtil jwtUtil;
    private final UserService userService;

    public SecurityContextRepository(AuthenticationManager authenticationManager, JWTUtil jwtUtil, UserService userService) {
        this.authenticationManager = authenticationManager;
        this.jwtUtil = jwtUtil;
        this.userService = userService;
    }

    @Override
    public SecurityContext loadContext(HttpRequestResponseHolder requestResponseHolder) {
        HttpServletRequest request = requestResponseHolder.getRequest();


        log.log(Level.INFO, String.format("REQUEST HOLDER %s : ", requestResponseHolder));

        String authHeader = String.valueOf(request.getHeaders(HttpHeaders.AUTHORIZATION));

        log.log(Level.INFO, String.format("REQUEST : %s", request));

        log.log(Level.INFO, String.format("Authorization Token : %s", authHeader));

        String authToken = null;
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            authToken = authHeader.substring(7);

            log.log(Level.WARNING, "Bearer token found and is valid.");
        } else {
            log.log(Level.WARNING, "Couldn't find bearer string, will ignore the header.");
        }

        boolean otpAuthenticated = false;
        String otpCheck = request.getHeader("otpAuthenticated");
        if ((otpCheck != null && otpCheck.equalsIgnoreCase("true"))
            || (request.getRequestURI().equals("/api/v1/authentication/otp") || request.getRequestURI().equals("/api/v1/authentication/resend-otp") ||
                request.getRequestURI().equals("/users/accept-terms"))) {
            otpAuthenticated = true;
        }

        if (authToken != null && otpAuthenticated) {
            Authentication auth = new UsernamePasswordAuthenticationToken(authToken, authToken);

            log.log(Level.WARNING, String.format("Auth [ %s ] ", auth));

            email = jwtUtil.getEmailFromToken(authToken);

            return (SecurityContext) this.authenticationManager.authenticate(auth);
        } else {
            return SecurityContextHolder.getContext();
        }
    }

    @Override
    public void saveContext(SecurityContext context, HttpServletRequest request, HttpServletResponse response) {

    }

    @Override
    public boolean containsContext(HttpServletRequest request) {
        return false;
    }


    public Optional<User> currentUser() {

        return this.userService.getLoggedInUser(email);
    }
}
