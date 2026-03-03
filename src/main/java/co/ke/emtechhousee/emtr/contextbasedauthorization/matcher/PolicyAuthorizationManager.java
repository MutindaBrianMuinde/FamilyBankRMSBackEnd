//package co.ke.emtechhousee.emtr.contextbasedauthorization.matcher;
//
//import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
//import co.ke.emtechhousee.emtr.contextbasedauthorization.annotation.CustomAuthenticationToken;
//import com.fasterxml.jackson.databind.JsonNode;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import jakarta.servlet.http.HttpServletRequest;
//import lombok.RequiredArgsConstructor;
//import lombok.extern.slf4j.Slf4j;
//import org.springframework.security.access.AccessDeniedException;
//import org.springframework.security.authorization.AuthorizationDecision;
//import org.springframework.security.authorization.AuthorizationManager;
//import org.springframework.security.core.Authentication;
//import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
//import org.springframework.web.util.ContentCachingRequestWrapper;
//
//import java.io.BufferedReader;
//import java.io.InputStreamReader;
//import java.util.function.Supplier;
//import java.util.stream.Collectors;
//
//@Slf4j
//@RequiredArgsConstructor
//public class PolicyAuthorizationManager implements AuthorizationManager<RequestAuthorizationContext> {
//
//    private final String requiredPermission;
//    private final PERMISSION_CATEGORY category;
//    private final String moduleField; // null for CONFIG
//    private final PolicyEnforcer policyEnforcer;
//
//    @Override
//    public AuthorizationDecision check(Supplier<Authentication> authSupplier,
//                                       RequestAuthorizationContext context) {
//        Authentication authentication = authSupplier.get();
//
//        if (authentication == null || !authentication.isAuthenticated()) {
//            return new AuthorizationDecision(false);
//        }
//        if (!(authentication instanceof CustomAuthenticationToken token)) {
//            return new AuthorizationDecision(false);
//        }
//
//        try {
//            switch (category) {
//                case CONFIG -> policyEnforcer.enforceConfig(token, requiredPermission);
//                case MODULE -> {
//                    String moduleKey = extractModuleFromRequest(context.getRequest());
//                    policyEnforcer.enforceModule(token, requiredPermission, moduleKey);
//                }
//                default -> { return new AuthorizationDecision(false); }
//            }
//            return new AuthorizationDecision(true);
//
//        } catch (AccessDeniedException e) {
//            return new AuthorizationDecision(false);
//        }
//    }
//
//    private String extractModuleFromRequest(HttpServletRequest request) {
//        try {
//            String body;
//            if (request instanceof ContentCachingRequestWrapper wrapper) {
//                byte[] bytes = wrapper.getContentAsByteArray();
//                body = bytes.length > 0
//                        ? new String(bytes, wrapper.getCharacterEncoding())
//                        : new BufferedReader(new InputStreamReader(request.getInputStream()))
//                        .lines().collect(Collectors.joining());
//            } else {
//                body = request.getReader().lines().collect(Collectors.joining());
//            }
//
//            JsonNode node = new ObjectMapper().readTree(body);
//            JsonNode field = node.get(moduleField);
//            return field != null ? field.asText() : null;
//
//        } catch (Exception e) {
//            log.error("Failed to read '{}' from request body", moduleField, e);
//            return null;
//        }
//    }
//}