package co.ke.emtechhousee.emtr.ai.rag.handler;

import co.ke.emtechhousee.emtr.ai.rag.model.AiChatMessage;
import co.ke.emtechhousee.emtr.ai.rag.model.AiResponseChunk;
import co.ke.emtechhousee.emtr.ai.rag.model.RagContext;
import co.ke.emtechhousee.emtr.ai.rag.service.RagService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

@Controller
@Slf4j
@RequiredArgsConstructor
public class AiChatHandler {

    private final RagService ragService;
    private final SimpMessagingTemplate messagingTemplate;

    @MessageMapping("/ai.chat")
    public void handleChat(AiChatMessage message) {
        String sessionId   = message.getSessionId();
        String destination = "/topic/ai.response." + sessionId;
        long   tRequest    = System.currentTimeMillis();

        String docType = "agent".equals(message.getMode()) ? "technical" : "user_guide";
        log.info("════ AI REQUEST  session={}  mode={}  doc_type={}  q=\"{}\"",
                sessionId, message.getMode() == null ? "assistant" : message.getMode(),
                docType, message.getQuestion());

        // ── Step 1: Retrieval ─────────────────────────────────────────────────
        RagContext context;
        try {
            context = ragService.retrieveContext(message.getQuestion(), docType);
        } catch (Exception e) {
            log.error("RAG retrieval failed for session {} — {}", sessionId, e.getMessage(), e);
            messagingTemplate.convertAndSend(destination,
                    AiResponseChunk.error(sessionId, "Failed to search knowledge base: " + e.getMessage()));
            return;
        }
        log.info("RAG retrieve returned in {}ms — grounded={}",
                System.currentTimeMillis() - tRequest, context.isGrounded());

        // ── Step 2: No relevant content ───────────────────────────────────────
        if (!context.isGrounded()) {
            log.info("No context above threshold for session {} — sending NO_CONTEXT", sessionId);
            messagingTemplate.convertAndSend(destination, AiResponseChunk.noContext(sessionId));
            return;
        }

        // ── Step 3: Push sources immediately ─────────────────────────────────
        messagingTemplate.convertAndSend(destination,
                AiResponseChunk.sources(sessionId, context.getSources()));
        log.info("SOURCES frame sent → {}  ({} chunk(s))",
                destination, context.getSources().size());

        // ── Step 4–6: Stream generation ───────────────────────────────────────
        // subscribe() is non-blocking; handler returns immediately while tokens
        // are pushed to the WebSocket from a Reactor thread as they arrive.
        ragService.streamAnswer(context, message.getQuestion())
                .subscribe(
                        token -> messagingTemplate.convertAndSend(destination,
                                AiResponseChunk.chunk(sessionId, token)),

                        error -> {
                            log.error("Streaming error for session {} — {}", sessionId, error.getMessage(), error);
                            messagingTemplate.convertAndSend(destination,
                                    AiResponseChunk.error(sessionId, "Generation error: " + error.getMessage()));
                        },

                        () -> {
                            long wallMs = System.currentTimeMillis() - tRequest;
                            log.info("════ AI COMPLETE  session={}  wall={}ms", sessionId, wallMs);
                            messagingTemplate.convertAndSend(destination,
                                    AiResponseChunk.done(sessionId));
                        }
                );

        log.info("Handler returning (non-blocking) — session={}", sessionId);
    }
}
