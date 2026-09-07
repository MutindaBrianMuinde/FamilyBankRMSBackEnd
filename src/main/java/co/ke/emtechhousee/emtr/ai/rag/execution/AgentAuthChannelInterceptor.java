package co.ke.emtechhousee.emtr.ai.rag.execution;

import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Promotes the handshake-captured {@link AgentAuthContext} into the STOMP session attributes on the
 * CONNECT frame, and fills any gaps from STOMP native headers (Phase 6, auth Option 1).
 *
 * <p>{@link AgentAuthHandshakeInterceptor} places the context in the handshake attributes, which
 * Spring copies onto the STOMP session attributes automatically; this interceptor is where we can
 * also read the {@code X-User-Id} native STOMP CONNECT header the client sends and reconcile it, so
 * downstream message handling can retrieve a complete context from the session.
 */
@Component
@Slf4j
public class AgentAuthChannelInterceptor implements ChannelInterceptor {

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        if (accessor.getCommand() == null) {
            return message;
        }

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
            if (sessionAttributes == null) {
                return message;
            }

            AgentAuthContext fromHandshake =
                    (AgentAuthContext) sessionAttributes.get(AgentAuthContext.SESSION_KEY);

            // Reconcile with STOMP native CONNECT headers (client sends X-User-Id here).
            String nativeUserId = accessor.getFirstNativeHeader("X-User-Id");
            String nativeEntityId = accessor.getFirstNativeHeader("entityId");

            String token = fromHandshake != null ? fromHandshake.accessToken() : null;
            String refreshToken = fromHandshake != null ? fromHandshake.refreshToken() : null;
            String userId = firstNonBlank(fromHandshake != null ? fromHandshake.xUserId() : null, nativeUserId);
            String entityId = firstNonBlank(fromHandshake != null ? fromHandshake.entityId() : null, nativeEntityId);

            sessionAttributes.put(AgentAuthContext.SESSION_KEY,
                    new AgentAuthContext(token, refreshToken, userId, entityId));

            log.debug("STOMP CONNECT: agent auth context stored (hasToken={}, hasRefresh={}, xUserId={})",
                    token != null && !token.isBlank(),
                    refreshToken != null && !refreshToken.isBlank(), userId);
        }
        return message;
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        if (b != null && !b.isBlank()) return b;
        return null;
    }
}
