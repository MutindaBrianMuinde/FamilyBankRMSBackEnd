//package co.ke.emtechhousee.emtr.contextbasedauthorization.matcher;
//
//import co.ke.emtechhousee.emtr.contextbasedauthorization.annotation.CustomAuthenticationToken;
//import lombok.extern.slf4j.Slf4j;
//import org.springframework.security.access.AccessDeniedException;
//import org.springframework.stereotype.Component;
//
//import java.util.List;
//
//@Slf4j
//@Component
//public class PolicyEnforcer {
//
//    public void enforceConfig(CustomAuthenticationToken token, String requiredPermission) {
//        List<String> configPerms = token.getModulePermissionsMap()
//                .getOrDefault("CONFIG", List.of());
//
//        boolean hasPermission = configPerms.stream()
//                .anyMatch(p -> p.equalsIgnoreCase(requiredPermission));
//
//        if (!hasPermission) {
//            log.warn("ACCESS DENIED — user lacks CONFIG permission: {}", requiredPermission);
//            throw new AccessDeniedException(
//                    "Access denied: missing permission [" + requiredPermission + "]"
//            );
//        }
//    }
//
//    public void enforceModule(CustomAuthenticationToken token, String requiredPermission, String moduleKey) {
//        if (moduleKey == null) {
//            log.warn("ACCESS DENIED — could not resolve moduleKey");
//            throw new AccessDeniedException("Access denied: could not resolve moduleId");
//        }
//
//        if (!token.getModulePermissionsMap().containsKey(moduleKey)) {
//            log.warn("ACCESS DENIED — user has no access to module: {} for permission: {}", moduleKey, requiredPermission);
//            throw new AccessDeniedException(
//                    "Access denied: no access to module [" + moduleKey + "]"
//            );
//        }
//
//        List<String> permissionsForModule = token.getModulePermissionsMap().get(moduleKey);
//
//        if (permissionsForModule == null || permissionsForModule.isEmpty()) {
//            throw new AccessDeniedException(
//                    "Access denied: no permissions on module [" + moduleKey + "]"
//            );
//        }
//
//        boolean hasPermission = permissionsForModule.stream()
//                .anyMatch(p -> p.equalsIgnoreCase(requiredPermission));
//
//        if (!hasPermission) {
//            log.warn("ACCESS DENIED — user lacks permission {} on module {}", requiredPermission, moduleKey);
//            throw new AccessDeniedException(
//                    "Access denied: missing permission [" + requiredPermission + "] on module [" + moduleKey + "]"
//            );
//        }
//    }
//}
