package co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.matcher;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.annotation.CustomAuthenticationToken;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;

@Slf4j
@Component
public class PolicyEnforcer {

    public void enforceConfig(CustomAuthenticationToken token, String requiredPermission) {
        List<String> configPerms = token.getModulePermissionsMap()
                .getOrDefault("CONFIG", List.of());
        boolean hasPermission = token.getAuthorities()
                .stream()
                .anyMatch(a -> a.getAuthority().equalsIgnoreCase(requiredPermission));
log.warn("Has permission? {}", hasPermission);
        if (!hasPermission) {
            log.warn("ACCESS DENIED — user lacks CONFIG permission: {}", requiredPermission);
            throw new AccessDeniedException(
                    "Access denied: missing permission [" + requiredPermission + "]"
            );
        }
    }

    public void enforceModule(CustomAuthenticationToken token, String requiredPermission, String moduleKey)  {
        if (moduleKey == null) {
            log.warn("ACCESS DENIED — could not resolve moduleKey");

        }




        if (!token.getModulePermissionsMap().containsKey(moduleKey)) {
            log.warn("ACCESS DENIED — user has no access to module: {} for permission: {}", moduleKey, requiredPermission);

            throw new AccessDeniedException(
                    "Access denied: no access to module [" + moduleKey + "]"
            );
        }

        List<String> permissionsForModule = token.getModulePermissionsMap().get(moduleKey);

        if (permissionsForModule == null || permissionsForModule.isEmpty()) {

            throw new AccessDeniedException(
                    "Access denied: no permissions on module [" + moduleKey + "]"
            );
        }

        boolean hasPermission = permissionsForModule.stream()
                .anyMatch(p -> p.equalsIgnoreCase(requiredPermission));

        if (!hasPermission) {
            log.warn("ACCESS DENIED — user lacks permission {} on module {}", requiredPermission, moduleKey);

            throw new AccessDeniedException(
                    "Access denied: missing permission [" + requiredPermission + "] on module [" + moduleKey + "]"
            );
        }
    }


    public List<Long> getModuleIdsWithPermission(CustomAuthenticationToken token, String requiredPermission) {
        Map<String, List<String>> modulePermissionsMap = token.getModulePermissionsMap();
        if (modulePermissionsMap == null || modulePermissionsMap.isEmpty()) {
            return List.of();
        }

        return modulePermissionsMap.entrySet().stream()
                .filter(entry -> entry.getValue() != null && entry.getValue().stream()
                        .anyMatch(permission -> permission.equalsIgnoreCase(requiredPermission)))
                .map(entry -> {
                    try {
                        return Long.valueOf(entry.getKey());
                    } catch (NumberFormatException e) {
                        log.warn("Non-numeric module key in modulePermissionsMap: {}", entry.getKey());
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .toList();
    }
}
