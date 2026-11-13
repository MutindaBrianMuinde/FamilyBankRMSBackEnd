package co.ke.emtechhousee.emtr.ai.rag.execution;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Map;

/**
 * Captures the caller's auth context during the SockJS/WebSocket <b>handshake</b> (Phase 6).
 *
 * <p>The {@code accessToken} is an HttpOnly cookie, so it is only visible on the underlying HTTP
 * handshake request — never in a later STOMP frame. We read it here (plus the {@code X-User-Id} and
 * {@code entityId}, which the client sends as a query param/header) and stash an
 * {@link AgentAuthContext} into the handshake attributes. {@link AgentAuthChannelInterceptor} then
 * promotes it into the STOMP session attributes at CONNECT.
 *
 * <p>Note: the handshake itself is intentionally not gated by {@code AuthTokenFilter} (it bypasses
 * {@code /ws}); real authorization still happens when the execution engine replays the token against
 * the target endpoint, so a missing/invalid token simply yields 401s per-tool-call rather than a
 * privileged action.
 */
@Component
@Slf4j
public class AgentAuthHandshakeInterceptor implements HandshakeInterceptor {

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        if (request instanceof ServletServerHttpRequest servletRequest) {
            HttpServletRequest http = servletRequest.getServletRequest();

            String accessToken = readCookie(http, "accessToken");
            String refreshToken = readCookie(http, "refreshToken");

            // The client sends X-User-Id as a query param on the SockJS URL (and as a connect header).
            String xUserId = firstNonBlank(http.getHeader("x-user-id"), http.getParameter("X-User-Id"));
            String entityId = firstNonBlank(http.getHeader("entityId"), http.getParameter("entityId"));

            attributes.put(AgentAuthContext.SESSION_KEY,
                    new AgentAuthContext(accessToken, refreshToken, xUserId, entityId));
            log.debug("Captured agent auth context at handshake (hasToken={}, hasRefresh={}, xUserId={})",
                    accessToken != null && !accessToken.isBlank(),
                    refreshToken != null && !refreshToken.isBlank(), xUserId);
        }
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
        // no-op
    }

    private String readCookie(HttpServletRequest http, String name) {
        Cookie[] cookies = http.getCookies();
        if (cookies == null) return null;
        for (Cookie c : cookies) {
            if (name.equals(c.getName())) {
                String v = c.getValue();
                return v == null ? null : v.replace("Bearer ", "");
            }
        }
        return null;
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        if (b != null && !b.isBlank()) return b;
        return null;
    }
}
