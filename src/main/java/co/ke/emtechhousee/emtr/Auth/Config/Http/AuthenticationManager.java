package co.ke.emtechhousee.emtr.Auth.Config.Http;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.Auth.Utilities.JWTUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.java.Log;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.logging.Level;
import java.util.stream.Collectors;

@Log
@Component
public class AuthenticationManager implements org.springframework.security.authentication.AuthenticationManager {

    private final UserService userService;
    private final JWTUtil jwtUtil;

    public AuthenticationManager(UserService userService, JWTUtil jwtUtil) {
        this.userService = userService;
        this.jwtUtil = jwtUtil;
    }

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        if (authentication.getPrincipal() != null) {
            String authToken = authentication.getPrincipal().toString();

            String email = jwtUtil.getEmailFromToken(authToken);

            List<RoleConfig> roles = this.userService.validateUser(email);
            if (roles != null && !roles.isEmpty()) {
                 return new UsernamePasswordAuthenticationToken(authentication.getPrincipal(),
                        authentication.getCredentials())
//                        roles.stream().map(RoleConfig::getAccessRights)
//                                .toList().stream().flatMap(Collection::stream)
//                                .toList().stream().map(s -> new SimpleGrantedAuthority(s.name())).distinct()
//                                .collect(Collectors.toList()));
            ;} else {
               return authentication;
            }
        } else {
            log.log(Level.WARNING, String.format("Http validate auth no authenticate [ %s ]", authentication));
            return new UsernamePasswordAuthenticationToken("", "");
        }
    }
}
