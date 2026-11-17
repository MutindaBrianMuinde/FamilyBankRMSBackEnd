package co.ke.emtechhousee.emtr.notificationengine.websocketconfig;

import co.ke.emtechhousee.emtr.ai.rag.execution.AgentAuthChannelInterceptor;
import co.ke.emtechhousee.emtr.ai.rag.execution.AgentAuthHandshakeInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class StompConfig implements WebSocketMessageBrokerConfigurer {

    private final AgentAuthHandshakeInterceptor agentAuthHandshakeInterceptor;
    private final AgentAuthChannelInterceptor agentAuthChannelInterceptor;

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue");
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*")
                // Capture the caller's auth context (accessToken cookie + x-user-id + entityId) at
                // the handshake so the Phase 6 execution engine can act as the requesting user.
                .addInterceptors(agentAuthHandshakeInterceptor)
                .withSockJS();
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        // Promote the handshake auth context onto the STOMP session at CONNECT.
        registration.interceptors(agentAuthChannelInterceptor);
    }
}