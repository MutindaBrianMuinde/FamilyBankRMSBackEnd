package co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.matcher;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.annotation.CustomAuthenticationToken;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Slf4j
@Component
public class PolicyEnforcer {

    public void enforceConfig(CustomAuthenticationToken token, String requiredPermission) {
        List<String> configPerms = token.getModulePermissionsMap()
                .getOrDefault("CONFIG", List.of());
//                List<String> configPerms = token.getAuthorities().stream().toString().toList());
//log.warn("Coming from security context Config perms {}", configPerms);
//log.warn("Permissions from endpoint {}", requiredPermission);
//        boolean hasPermission = configPerms.stream()
//                .anyMatch(p -> p.equalsIgnoreCase(requiredPermission));

        boolean hasPermission = token.getAuthorities()
                .stream()
                .anyMatch(a -> a.getAuthority().equalsIgnoreCase(requiredPermission));
log.warn("Has permission? {}", hasPermission);
        if (!hasPermission) {
            log.warn("ACCESS DENIED — user lacks CONFIG permission: {}", requiredPermission);
            throw new AccessDeniedException(
//                    HttpStatus.FORBIDDEN,
                    "Access denied: missing permission [" + requiredPermission + "]"
//                    ,
//                    "ACCESS_DENIED"
            );
        }
    }

    public void enforceModule(CustomAuthenticationToken token, String requiredPermission, String moduleKey)  {
        if (moduleKey == null) {
            log.warn("ACCESS DENIED — could not resolve moduleKey");
//            throw new AccesDeniedException(
//                    HttpStatus.FORBIDDEN,
//                    "Access denied: could not resolve moduleId",
//                    "ACCESS_DENIED"
//            );
//            throw new AccessDeniedException("Access denied: could not resolve moduleId");
        }




        if (!token.getModulePermissionsMap().containsKey(moduleKey)|| !Objects.equals(moduleKey, "-1")) {
            log.warn("ACCESS DENIED — user has no access to module: {} for permission: {}", moduleKey, requiredPermission);
//            throw new AccessDeniedException(
//                    HttpStatus.FORBIDDEN,
//                    "Access denied: no access to module [" + moduleKey + "]",
//                    "ACCESS_DENIED"
//            );
            throw new AccessDeniedException(
                    "Access denied: no access to module [" + moduleKey + "]"
            );
        }

        List<String> permissionsForModule = token.getModulePermissionsMap().get(moduleKey);

        if (permissionsForModule == null || permissionsForModule.isEmpty()) {
//            throw new AccesDeniedException(
//                    HttpStatus.FORBIDDEN,
//                    "Access denied: no permissions on module [" + moduleKey + "]",
//                    "ACCESS_DENIED"
//            );
            throw new AccessDeniedException(
                    "Access denied: no permissions on module [" + moduleKey + "]"
            );
        }

        boolean hasPermission = permissionsForModule.stream()
                .anyMatch(p -> p.equalsIgnoreCase(requiredPermission));

        if (!hasPermission) {
            log.warn("ACCESS DENIED — user lacks permission {} on module {}", requiredPermission, moduleKey);
//            throw new AccesDeniedException(
//                    HttpStatus.FORBIDDEN,
//                    "Access denied: missing permission [" + requiredPermission + "] on module [" + moduleKey + "]",
//                    "ACCESS_DENIED"
//            );
            throw new AccessDeniedException(
                    "Access denied: missing permission [" + requiredPermission + "] on module [" + moduleKey + "]"
            );
        }
    }
}
