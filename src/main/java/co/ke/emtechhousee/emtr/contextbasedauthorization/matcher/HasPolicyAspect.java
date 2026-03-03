//package co.ke.emtechhousee.emtr.contextbasedauthorization.matcher;
//
//import co.ke.emtechhousee.emtr.contextbasedauthorization.annotation.CustomAuthenticationToken;
//import co.ke.emtechhousee.emtr.contextbasedauthorization.annotation.HasContextualPolicy;
//import lombok.RequiredArgsConstructor;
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
//
//@Slf4j
//@Aspect
//@Component
//@RequiredArgsConstructor
//public class HasPolicyAspect {
//
//    private final PolicyEnforcer policyEnforcer;
//
//    @Around("@annotation(hasPolicy)")
//    public Object enforce(ProceedingJoinPoint joinPoint, HasContextualPolicy hasPolicy) throws Throwable {
//        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
//
//        if (authentication == null || !authentication.isAuthenticated()) {
//            throw new AccessDeniedException("Not authenticated");
//        }
//        if (!(authentication instanceof CustomAuthenticationToken token)) {
//            throw new AccessDeniedException("Invalid authentication token type");
//        }
//
//        switch (hasPolicy.category()) {
//            case CONFIG -> policyEnforcer.enforceConfig(token, hasPolicy.permission());
//            case MODULE -> {
//                String moduleKey = extractFieldFromArgs(joinPoint.getArgs(), hasPolicy.moduleField());
//                policyEnforcer.enforceModule(token, hasPolicy.permission(), moduleKey);
//            }
//            default -> throw new AccessDeniedException("Unknown permission category");
//        }
//
//        return joinPoint.proceed();
//    }
//
//    // --- reflection helpers stay exactly as they are ---
//    private String extractFieldFromArgs(Object[] args, String fieldName) {
//        for (Object arg : args) {
//            if (arg == null) continue;
//            try {
//                Field field = findField(arg.getClass(), fieldName);
//                if (field != null) {
//                    field.setAccessible(true);
//                    Object val = field.get(arg);
//                    return val != null ? val.toString() : null;
//                }
//            } catch (IllegalAccessException e) {
//                log.error("Reflection failed reading field '{}' from {}", fieldName, arg.getClass().getSimpleName(), e);
//            }
//        }
//        return null;
//    }
//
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