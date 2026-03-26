package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.components;


import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos.BoundaryDecisionMessage;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos.BoundaryDetectedEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Slf4j
@RequiredArgsConstructor
public class BoundaryHandler extends TextWebSocketHandler {

    private final BoundaryReviewRegistry registry;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    private final Map<String, WebSocketSession> activeSessions = new ConcurrentHashMap<>();


    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String key = extractKey(session);
        if (key != null) {
            activeSessions.put(key, session);
            log.info("Serial for frontend connected key=[{}]", key);
            sendJson(session, typeNode("CONNECTED").put("message", "Waiting for serial detection..."));
        } else {
            log.warn("Serial socket missing query params — closing.");
            try { session.close(CloseStatus.BAD_DATA); } catch (Exception ignored) {}
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String key = extractKey(session);
        if (key != null) {
            activeSessions.remove(key);
            log.info("Serial socket disconnected key=[{}] status=[{}]", key, status);
        }
    }



    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            BoundaryDecisionMessage decision = objectMapper.readValue(
                    message.getPayload(), BoundaryDecisionMessage.class);

            if (decision.boundaryRunningBalance() == null) {
                sendJson(session, typeNode("ERROR")
                        .put("reason", "boundaryRunningBalance must not be null."));
                return;
            }

            if (!registry.isValidTranId(
                    decision.moduleTypeId(),
                    decision.sessionId(),
                    decision.reconDate(),
                    decision.boundaryTranId())) {
                sendJson(session, typeNode("ERROR")
                        .put("reason", "tranId [" + decision.boundaryTranId() +
                                "] not found in staged transactions. " +
                                "Verify the tranId is correct."));
                log.warn("Serial override rejected — tranId=[{}] not in staged set.", decision.boundaryTranId());
                return;
            }


            boolean delivered = registry.submitDecision(decision);
            if (delivered) {
                sendJson(session, typeNode("DECISION_ACCEPTED").put("tranId", decision.boundaryTranId()));
            } else {
                sendJson(session, typeNode("ERROR")
                        .put("reason", "No active recon session waiting. " +
                                "Recon may have timed out — please retry."));
            }

        } catch (Exception e) {
            log.error("Error processing message — {}", e.getMessage(), e);
            sendJson(session, typeNode("ERROR").put("reason", "Invalid message format: " + e.getMessage()));
        }
    }


    public boolean pushBoundaryEvent(BoundaryDetectedEvent event) {
        String key = buildKey(event.moduleTypeId(), event.sessionId(), event.reconDate());
        WebSocketSession session = activeSessions.get(key);

        if (session == null || !session.isOpen()) {
            return false;
        }

        try {
            ObjectNode node = objectMapper.valueToTree(event);
            node.put("type", "BOUNDARY_DETECTED");
            sendJson(session, node);
            return true;
        } catch (Exception e) {
            return false;
        }
    }


    public void pushReconComplete(Long moduleTypeId, Long sessionId, String reconDate) {
        pushStatusEvent(moduleTypeId, sessionId, reconDate, "RECON_COMPLETE", null);
    }

    public void pushReconFailed(Long moduleTypeId, Long sessionId,
                                String reconDate, String reason) {
        pushStatusEvent(moduleTypeId, sessionId, reconDate, "RECON_FAILED", reason);
    }

    private void pushStatusEvent(Long moduleTypeId, Long sessionId,
                                 String reconDate, String type, String reason) {
        String key = buildKey(moduleTypeId, sessionId, reconDate);
        WebSocketSession session = activeSessions.get(key);
        if (session == null || !session.isOpen()) return;

        ObjectNode node = typeNode(type);
        if (reason != null) node.put("reason", reason);
        sendJson(session, node);
    }



    private void sendJson(WebSocketSession session, ObjectNode node) {
        try {
            session.sendMessage(new TextMessage(objectMapper.writeValueAsString(node)));
        } catch (Exception e) {
            log.error("Failed to send message — {}", e.getMessage());
        }
    }

    private ObjectNode typeNode(String type) {
        return objectMapper.createObjectNode().put("type", type);
    }

    private String extractKey(WebSocketSession session) {
        String query = session.getUri() != null ? session.getUri().getQuery() : null;
        if (query == null) return null;
        try {
            Map<String, String> params = parseQuery(query);
            String moduleTypeId = params.get("moduleTypeId");
            String sessionId    = params.get("sessionId");
            String reconDate    = params.get("reconDate");
            if (moduleTypeId == null || sessionId == null || reconDate == null) return null;
            return buildKey(Long.parseLong(moduleTypeId),
                    Long.parseLong(sessionId), reconDate);
        } catch (Exception e) {
            return null;
        }
    }

    private String buildKey(Long moduleTypeId, Long sessionId, String reconDate) {
        return moduleTypeId + ":" + sessionId + ":" + reconDate;
    }

    private Map<String, String> parseQuery(String query) {
        Map<String, String> params = new ConcurrentHashMap<>();
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) params.put(kv[0], kv[1]);
        }
        return params;
    }
}