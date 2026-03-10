package co.ke.emtechhousee.emtr.Auth.Config.Http;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigService;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.contextbasedauthorization.annotation.CustomAuthenticationToken;
import co.ke.emtechhousee.emtr.Auth.Utilities.JWTUtil;
import co.ke.emtechhousee.emtr.Auth.policies.PoliciesService;
import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class AuthenticationManager implements org.springframework.security.authentication.AuthenticationManager {

    private final UserService userService;
    private final JWTUtil jwtUtil;
    private final RoleConfigService roleConfigService;
    public final PoliciesService policiesService;
//    private final SecurityContextRepository securityContextRepository;

    public AuthenticationManager(UserService userService, JWTUtil jwtUtil, RoleConfigService roleConfigService, PoliciesService policiesService) {
        this.userService = userService;
        this.jwtUtil = jwtUtil;
        this.roleConfigService = roleConfigService;
        this.policiesService = policiesService;
//        this.securityContextRepository = securityContextRepository;
    }

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
//        if (authentication.getPrincipal() != null) {
//            String authToken = authentication.getPrincipal().toString();
//
//            String email = jwtUtil.getEmailFromToken(authToken);
////
////            RoleConfig role = this.userService.validateUser(email);
//            if (role != null) {
//                var policies = roleConfigService.getPolicyRoles(role);
//                var permissions = policiesService.getPermissionsByPoliciesIds(policies.stream().map(PolicyConfiGRequestDTO::id).collect(Collectors.toList()));
//                return new UsernamePasswordAuthenticationToken(authentication.getPrincipal(),
//                        authentication.getCredentials())
//                role.stream().map(RoleConfig::)
//                        .toList().stream().flatMap(Collection::stream)
//                        .toList().stream().map(s -> new SimpleGrantedAuthority(s.name())).distinct()
//                        .collect(Collectors.toList()));
//                ;
//            } else {
//                return authentication;
//            }
//        } else {
//            log.log(Level.WARNING, String.format("Http validate auth no authenticate [ %s ]", authentication));
//            return new UsernamePasswordAuthenticationToken("", "");
//        }
//    }
        log.warn("Custom auth starting");

        if (authentication.getPrincipal() == null) {
            log.warn("Http validate auth no authenticate {}", authentication);
            return new UsernamePasswordAuthenticationToken("", "");

        }
        String authToken = authentication.getPrincipal().toString();
        String email = jwtUtil.getEmailFromToken(authToken);
        RoleConfig role = this.userService.validateUser(email);
        if (role == null) {
            return authentication;
        }
        List<PoliciesConfig> policies = roleConfigService.getPolicyRolesEntity(role);

        List<Long> policyIds = policies.stream()
                .map(PoliciesConfig::getId)
                .toList();
        List<Permissions> permissions = policiesService.getPermissionsByPoliciesIds(policyIds);
        List<SimpleGrantedAuthority> authorities = permissions.stream()
                .map(p -> new SimpleGrantedAuthority(p.getId().toString()))
                .distinct()
                .toList();

        CustomAuthenticationToken customToken = new CustomAuthenticationToken(
                authentication.getPrincipal(),
                authentication.getCredentials(),
                authorities,
                policyIds,
                buildModulePermissionsMap(policyIds, permissions)
        );
        log.warn("Custom auth res {}", customToken);
        return customToken;
    }

    private Map<String, List<String>> buildModulePermissionsMap(List<Long> policyIds, List<Permissions> permissions) {

        return policiesService.getModulePermissionsMap(policyIds, permissions);
    }


//    public Boolean hasPolicy(List<Long> moduleIds, List<Permissions> permissions, PERMISSION_CATEGORY permissionCategory) {
//        switch (permissionCategory){
//            case CONFIG -> {
//                var authorities= securityContextRepository.loadContext().getAuthentication().getAuthorities();
//                if(authorities==null || authorities.isEmpty()){
//                    throw new IllegalArgumentException("Not allowed to access the resource");
//                }else return permissions.equals(authorities);
//
//            }
//            case MODULE -> {
//                var authorities= securityContextRepository.loadContext().getAuthentication().getAuthorities();
//                var modules =securityContextRepository.loadContext().getAuthentication().getCredentials();
//                if(authorities==null || authorities.isEmpty()){
//                    throw new IllegalArgumentException("Not allowed to access the resource");
//                }else return modules.equals(authorities) && permissions.equals(authorities);
//
//            }
//        }
//    }
    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    public @interface HasPolicy {
        String permission();
        PERMISSION_CATEGORY category();
        String moduleField() default "moduleId"; // field name to scan from request body
    }


    }





