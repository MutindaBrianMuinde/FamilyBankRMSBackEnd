package co.ke.emtechhousee.emtr.ai.rag.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import co.ke.emtechhousee.emtr.ai.config.AiProperties;
import co.ke.emtechhousee.emtr.ai.rag.model.ChunkSource;
import co.ke.emtechhousee.emtr.ai.rag.model.RagContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * Retrieval-Augmented Generation (RAG) service.
 *
 * <p>Uses the {@link ModelResolver} to dynamically resolve chat and embedding models
 * from the database registry. This enables runtime model switching via the admin UI
 * without restarting the application.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class RagService {

    private final VectorStore vectorStore;
    private final AiProperties aiProperties;
    private final ModelResolver modelResolver;

    private static final int TOP_K = 5;
    private static final double SIMILARITY_THRESHOLD = 0.5;

    // ──────────────────────────────────────────────────────────────────────────
    // Step 1 — Retrieval
    // ──────────────────────────────────────────────────────────────────────────

    public RagContext retrieveContext(String question, String docType) {
        long tTotal = System.currentTimeMillis();
        
        // Resolve embedding model from registry (falls back to wired if no default)
        EmbeddingModel embeddingModel = modelResolver.embeddingModel();
        String embeddingName = modelResolver.defaultEmbeddingName();
        String ep = embeddingName != null ? "registry" : aiProperties.getEmbedding().getProvider();
        String em = embeddingName != null ? embeddingName : aiProperties.getEmbedding().getModel();
        int dim  = aiProperties.getEmbedding().getDimension();

        log.info("┌── RAG RETRIEVE ─────────────────────────────────────────────────────");
        log.info("│  question : \"{}\"", question);
        log.info("│  embed    : {}/{} ({}d)  top_k={}  threshold={}  doc_type={}",
                ep, em, dim, TOP_K, SIMILARITY_THRESHOLD, docType);

        // ── 1a: Embed question ─────────────────────────────────────────────────
        // We call the EmbeddingModel directly so we can time the embedding step
        // independently of the pgvector query that follows.
        long tEmbed = System.currentTimeMillis();
        float[] vector;
        try {
            vector = embeddingModel.embed(question);
        } catch (Exception e) {
            long embedFailMs = System.currentTimeMillis() - tEmbed;
            log.error("│  [1a embed] FAILED after {}ms — {}", embedFailMs, e.getMessage(), e);
            log.info("└─────────────────────────────────────────────────────────────────────");
            throw e;
        }
        long embedMs = System.currentTimeMillis() - tEmbed;
        log.info("│  [1a embed]   {}ms — {}d vector produced", embedMs, vector.length);

        // ── 1b: pgvector similarity search ────────────────────────────────────
        // vectorStore.similaritySearch() re-embeds the query internally before
        // hitting pgvector. The approximate DB-only time is searchMs − embedMs.
        long tSearch = System.currentTimeMillis();
        List<org.springframework.ai.document.Document> docs;
        try {
            docs = vectorStore.similaritySearch(
                    SearchRequest.builder()
                            .query(question)
                            .topK(TOP_K)
                            .similarityThreshold(SIMILARITY_THRESHOLD)
                            .filterExpression("doc_type == '" + docType + "'")
                            .build()
            );
        } catch (Exception e) {
            long searchFailMs = System.currentTimeMillis() - tSearch;
            log.error("│  [1b search] FAILED after {}ms — {}", searchFailMs, e.getMessage(), e);
            log.info("└─────────────────────────────────────────────────────────────────────");
            throw e;
        }
        long searchMs  = System.currentTimeMillis() - tSearch;
        long dbOnlyMs  = Math.max(0, searchMs - embedMs);
        long retrieveMs = System.currentTimeMillis() - tTotal;

        // searchMs = re-embed (~embedMs) + pgvector ANN + result fetch
        log.info("│  [1b search]  {}ms  (re-embed ~{}ms + pgvector ~{}ms)  →  {} chunk(s) above threshold",
                searchMs, embedMs, dbOnlyMs, docs.size());
        log.info("│  [retrieve]   total={}ms", retrieveMs);

        if (docs.isEmpty()) {
            log.info("│  result : NO MATCH — no chunk above similarity threshold {}", SIMILARITY_THRESHOLD);
            log.info("└─────────────────────────────────────────────────────────────────────");
            return RagContext.empty();
        }

        log.info("│  chunks retrieved (ordered by similarity):");
        for (int i = 0; i < docs.size(); i++) {
            var doc = docs.get(i);
            var meta = doc.getMetadata();
            String module   = meta.getOrDefault("module",   "—").toString();
            String feature  = meta.getOrDefault("feature",  "—").toString();
            String section  = meta.getOrDefault("section",  "—").toString();
            String chunkDocType = meta.getOrDefault("doc_type", "—").toString();
            Double score    = doc.getScore();
            String scoreStr = score != null ? String.format("%.4f", score) : "n/a";

            String text      = doc.getText() == null ? "" : doc.getText().strip();
            String connector = (i < docs.size() - 1) ? "├" : "└";
            log.info("│  {}─[{}] score={}  {} › {} › {}  [{}]",
                    connector, i + 1, scoreStr, module, feature, section, chunkDocType);
            log.info("│  │\n{}", text);
        }

        String contextText = docs.stream()
                .map(org.springframework.ai.document.Document::getText)
                .collect(Collectors.joining("\n\n---\n\n"));

        List<ChunkSource> sources = docs.stream()
                .map(doc -> ChunkSource.from(doc.getMetadata()))
                .toList();

        log.info("│  sources  : {}", sources.stream()
                .map(s -> s.getModule() + "/" + s.getSection()).toList());
        log.info("└── RAG RETRIEVE DONE  embed={}ms  pgvector≈{}ms  total={}ms ─────────",
                embedMs, dbOnlyMs, retrieveMs);

        return RagContext.builder()
                .grounded(true)
                .contextText(contextText)
                .sources(sources)
                .build();
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Step 2 — Generation (streaming)
    // ──────────────────────────────────────────────────────────────────────────

    public Flux<String> streamAnswer(RagContext context, String question) {
        // Resolve chat model from registry (falls back to wired if no default)
        String chatName = modelResolver.defaultChatName();
        String cp = chatName != null ? "registry" : aiProperties.getChat().getProvider();
        String cm = chatName != null ? chatName : aiProperties.getChat().getModel();
        String prompt = buildPrompt(question, context.getContextText());

        long tStream = System.currentTimeMillis();
        AtomicBoolean firstTokenLogged = new AtomicBoolean(false);
        AtomicInteger tokenCount = new AtomicInteger(0);
        AtomicLong tSubscribe = new AtomicLong(0);
        AtomicLong ttftMs = new AtomicLong(0);

        log.info("┌── RAG GENERATE ─────────────────────────────────────────────────────");
        log.info("│  chat     : {}/{}", cp, cm);
        log.info("│  prompt   : {} chars  context-chunks={}", prompt.length(), context.getSources().size());

        // Time the chatModel.stream() call itself.
        // Google GenAI SDK is EAGER: it opens the HTTP/2 connection and sends the prompt
        // before returning the Flux. The time here is pure Gemini API network latency
        // (connection + server acknowledgement), not Reactor subscription overhead.
        long tApiCall = System.currentTimeMillis();
        log.info("│  [api-call]   start — opening stream to {}/{}", cp, cm);
        var rawStream = modelResolver.streamingChat().stream(new Prompt(prompt));
        long apiCallMs = System.currentTimeMillis() - tApiCall;
        log.info("│  [api-call]   {}ms — Flux returned (SDK eagerly connected={})",
                apiCallMs, apiCallMs > 100);

        return rawStream
                .doOnSubscribe(s -> {
                    long sub = System.currentTimeMillis();
                    tSubscribe.set(sub);
                    log.info("│  [subscribed]   {}ms after api-call returned — handler subscribed",
                            sub - (tStream + apiCallMs));
                })
                .map(response -> {
                    if (response.getResult() == null) return "";
                    var output = response.getResult().getOutput();
                    if (output == null) return "";
                    String text = output.getText();
                    return text == null ? "" : text;
                })
                .filter(token -> !token.isBlank())
                .doOnNext(token -> {
                    if (firstTokenLogged.compareAndSet(false, true)) {
                        long ttft = System.currentTimeMillis() - tSubscribe.get();
                        ttftMs.set(ttft);
                        log.info("│  [first-token]  +{}ms — \"{}\"",
                                ttft, token.length() > 40 ? token.substring(0, 40) + "…" : token);
                    }
                    tokenCount.incrementAndGet();
                })
                .doOnComplete(() -> {
                    long genMs   = System.currentTimeMillis() - tSubscribe.get();
                    long totalMs = System.currentTimeMillis() - tStream;
                    log.info("│  [complete]     tokens={}  ttft={}ms  gen={}ms  total(build+stream)={}ms",
                            tokenCount.get(), ttftMs.get(), genMs, totalMs);
                    log.info("└── RAG GENERATE DONE ────────────────────────────────────────────────");
                })
                .doOnError(e -> {
                    long failMs = System.currentTimeMillis() - tStream;
                    log.error("│  [ERROR] {} after {}ms — {}",
                            e.getClass().getSimpleName(), failMs, e.getMessage(), e);
                    log.info("└── RAG GENERATE ERROR ───────────────────────────────────────────────");
                });
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Prompt construction
    // ──────────────────────────────────────────────────────────────────────────

    private String buildPrompt(String question, String contextText) {
        return """
                You are a helpful assistant for ReconMaster, a bank reconciliation platform.
                Answer the user's question using ONLY the information provided in the context below.
                Rules:
                - Be concise and accurate.
                - If the context does not contain a clear answer, say "I don't have enough information on that in the knowledge base."
                - Do not make up facts, figures, or steps that are not in the context.
                - Format your answer clearly; use bullet points or numbered steps when appropriate.

                Context:
                %s

                Question: %s

                Answer:
                """.formatted(contextText, question);
    }
}
