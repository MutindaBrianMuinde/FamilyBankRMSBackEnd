package co.ke.emtechhousee.emtr.ai.visualize.service;

import co.ke.emtechhousee.emtr.ai.rag.execution.AgentAuthContext;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * Builds an {@link AgentAuthContext} from an inbound HTTP request so tool execution over plain HTTP
 * (e.g. dashboard {@code execute-bindings}) forwards the <b>caller's own</b> credentials — never a
 * service account — exactly as the STOMP handshake does for the agent chat and as
 * {@code CompositeToolTestRunner} does for test runs.
 *
 * <p>Reads the {@code accessToken} / {@code refreshToken} cookies and the {@code x-user-id} /
 * {@code entityId} headers that {@code AuthTokenFilter} expects. The resulting context is handed to
 * {@code ToolExecutionEngine}, which rebuilds those headers on the server-to-self call.
 */
@Component
public class HttpAgentAuthResolver {

    public AgentAuthContext fromRequest(HttpServletRequest request) {
        if (request == null) {
            return new AgentAuthContext(null, null, null, null);
        }
        String accessToken = cookie(request, "accessToken");
        String refreshToken = cookie(request, "refreshToken");
        String xUserId = header(request, "x-user-id");
        String entityId = header(request, "entityId");
        return new AgentAuthContext(accessToken, refreshToken, xUserId, entityId);
    }

    private String cookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie c : cookies) {
            if (name.equals(c.getName())) {
                String v = c.getValue();
                return (v == null || v.isBlank()) ? null : v;
            }
        }
        return null;
    }

    private String header(HttpServletRequest request, String name) {
        String v = request.getHeader(name);
        return (v == null || v.isBlank()) ? null : v;
    }
}
