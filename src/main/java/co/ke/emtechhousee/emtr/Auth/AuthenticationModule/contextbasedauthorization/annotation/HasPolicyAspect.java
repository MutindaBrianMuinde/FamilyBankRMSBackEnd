//package co.ke.emtechhousee.emtr.contextbasedauthorization.annotation;
//
//import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
//import lombok.extern.slf4j.Slf4j;
//import org.aspectj.lang.ProceedingJoinPoint;
//import org.aspectj.lang.annotation.Around;
//import org.aspectj.lang.annotation.Aspect;
//import org.springframework.security.access.AccessDeniedException;
//import org.springframework.security.core.Authentication;
//import org.springframework.security.core.context.SecurityContextHolder;
//import org.springframework.stereotype.Component;
//
//import java.lang.reflect.Field;
//import java.util.List;
//
//@Slf4j
//@Aspect
//@Component
//public class HasPolicyAspect {
//
//    @Around("@annotation(hasPolicy)")
//    public Object enforce(ProceedingJoinPoint joinPoint, HasContextualPolicy hasPolicy) throws Throwable {
//
//        // 1. Pull authentication from security context
//        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
//        log.info("Authentication Before class: {}", authentication.getClass().getName());
//        log.info("Principal Before type: {}", authentication.getPrincipal().getClass().getName());
//        log.info("Authorities:Before {}", authentication.getAuthorities());
////        log.warn("Module Ids before {}",authentication.getDetails().toString());
//        if (authentication == null || !authentication.isAuthenticated()) {
//            throw new AccessDeniedException("Not authenticated");
//        }
//
//        if (!(authentication instanceof CustomAuthenticationToken token)) {
//            throw new AccessDeniedException("Invalid authentication token type");
//        }
//
//        String requiredPermission = hasPolicy.permission();
//        PERMISSION_CATEGORY category = hasPolicy.category();
//
//        switch (category) {
//
//            case CONFIG -> {
//                // Just check if the permission exists anywhere in their map values
//                boolean hasPermission = token.getModulePermissionsMap()
//                        .values()
//                        .stream()
//                        .flatMap(List::stream)
//                        .anyMatch(p -> p.equalsIgnoreCase(requiredPermission));
//
//                if (!hasPermission) {
//                    log.warn("ACCESS DENIED — user lacks CONFIG permission: {}", requiredPermission);
//                    throw new AccessDeniedException(
//                            "Access denied: missing permission [" + requiredPermission + "]"
//                    );
//                }
//            }
//
//            case MODULE -> {
//                // Extract moduleId from the request body argument via reflection
//                String moduleFieldName = hasPolicy.moduleField();
//                Object moduleIdValue = extractFieldFromArgs(joinPoint.getArgs(), moduleFieldName);
//                log.warn("Module field name {}  ::::::::::::::: moduleIdvalue === {} ", moduleFieldName, moduleIdValue);
//                if (moduleIdValue == null) {
//                    log.warn("ACCESS DENIED — could not extract field '{}' from request body", moduleFieldName);
//                    throw new AccessDeniedException(
//                            "Access denied: could not resolve moduleId from field [" + moduleFieldName + "]"
//                    );
//                }
//
//                String moduleKey = moduleIdValue.toString();
//                if (!token.getModulePermissionsMap().containsKey(moduleKey)) {
//                    log.warn("ACCESS DENIED — user has no access to module: {} to {}", moduleKey,requiredPermission);
//                    throw new AccessDeniedException(
//                            "Access denied: no access to module [" + moduleKey + "]"
//                    );
//                }
//
//                List<String> permissionsForModule = token.getModulePermissionsMap().get(moduleKey);
//
//                if (permissionsForModule == null || permissionsForModule.isEmpty()) {
//                    log.warn("ACCESS DENIED — user has no access to module: {}", moduleKey);
//                    throw new AccessDeniedException(
//                            "Access denied: no access to module [" + moduleKey + "]"
//                    );
//                }
//
//                boolean hasPermission = permissionsForModule.stream()
//                        .anyMatch(p -> p.equalsIgnoreCase(requiredPermission));
//
//                if (!hasPermission) {
//                    log.warn("ACCESS DENIED — user lacks permission {} on module {}", requiredPermission, moduleKey);
//                    throw new AccessDeniedException(
//                            "Access denied: missing permission [" + requiredPermission + "] on module [" + moduleKey + "]"
//                    );
//                }
//            }
//
//            default -> throw new AccessDeniedException("Unknown permission category");
//        }
//
//        return joinPoint.proceed();
//    }
//
//    /**
//     * Scans all method arguments looking for a field with the given name via reflection.
//     * Works on any POJO / DTO request body.
//     */
//    private Object extractFieldFromArgs(Object[] args, String fieldName) {
//        for (Object arg : args) {
//            if (arg == null) continue;
//            try {
//                Field field = findField(arg.getClass(), fieldName);
//                if (field != null) {
//                    field.setAccessible(true);
//                    return field.get(arg);
//                }
//            } catch (IllegalAccessException e) {
//                log.error("Reflection failed reading field '{}' from {}", fieldName, arg.getClass().getSimpleName(), e);
//            }
//        }
//        return null;
//    }
//
//    /**
//     * Walks up the class hierarchy to find the field (handles inheritance in DTOs).
//     */
//    private Field findField(Class<?> clazz, String fieldName) {
//        Class<?> current = clazz;
//        while (current != null && current != Object.class) {
//            try {
//                return current.getDeclaredField(fieldName);
//            } catch (NoSuchFieldException e) {
//                current = current.getSuperclass();
//            }
//        }
//        return null;
//    }
//}