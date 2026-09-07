package co.ke.emtechhousee.emtr.ai.adminconfig.provider;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;

/**
 * Provider/model context defaults for LLM registration.
 *
 * <p>When an admin registers an LLM but leaves {@code contextWindow} and/or {@code maxOutputTokens}
 * blank, we fill in sensible provider- and model-aware defaults so downstream features that depend
 * on those values (notably conversation auto-compaction, which trims history at 80% of the usable
 * input budget) have something concrete to work with instead of a null.
 *
 * <h3>How the values are chosen</h3>
 * Matching is by well-known substrings of the model name first (e.g. "gpt-4o", "claude-3-5",
 * "gemini-1.5"), falling back to a conservative per-provider default when the name is unrecognised.
 * These are intentionally <b>lower-bound-ish</b> estimates: it is safe for compaction to trigger a
 * little early, but dangerous to overestimate the window and blow the provider's hard limit. Admins
 * can always override the exact numbers in the form.
 *
 * <p>All values are best-effort reference figures for common models as of authoring; they are not
 * guarantees and are deliberately easy to override.
 */
public final class ModelDefaults {

    private ModelDefaults() {}

    /** A resolved pair of (context window, max output tokens). */
    public record ContextDefaults(long contextWindow, int maxOutputTokens) {}

    /** Conservative fallback when nothing else matches. */
    private static final ContextDefaults FALLBACK = new ContextDefaults(8_192L, 2_048);

    /**
     * Resolve default (contextWindow, maxOutputTokens) for a model. Never returns null.
     *
     * @param provider  the model provider (may be null → uses name/fallback only)
     * @param modelName the model identifier as registered (may be null/blank → provider fallback)
     */
    public static ContextDefaults resolve(ModelProvider provider, String modelName) {
        String n = modelName == null ? "" : modelName.toLowerCase().trim();

        // ── Name-based matches (provider-agnostic; also covers Bedrock/Azure-hosted variants) ──
        // OpenAI family
        if (n.contains("gpt-4o") || n.contains("gpt-4.1") || n.contains("o1") || n.contains("o3")
                || n.contains("gpt-4-turbo")) {
            return new ContextDefaults(128_000L, 4_096);
        }
        if (n.contains("gpt-4-32k")) return new ContextDefaults(32_768L, 4_096);
        if (n.contains("gpt-4")) return new ContextDefaults(8_192L, 4_096);
        if (n.contains("gpt-3.5") || n.contains("gpt-35")) return new ContextDefaults(16_385L, 4_096);

        // Anthropic Claude family (200k window; 4k–8k typical output cap)
        if (n.contains("claude-3-5") || n.contains("claude-3.5") || n.contains("claude-3-7")
                || n.contains("claude-3.7") || n.contains("claude-sonnet-4") || n.contains("claude-opus-4")
                || n.contains("claude-4")) {
            return new ContextDefaults(200_000L, 8_192);
        }
        if (n.contains("claude-3") || n.contains("claude-2.1")) return new ContextDefaults(200_000L, 4_096);
        if (n.contains("claude-2") || n.contains("claude-instant")) return new ContextDefaults(100_000L, 4_096);
        if (n.contains("claude")) return new ContextDefaults(200_000L, 4_096);

        // Google Gemini family (large windows)
        if (n.contains("gemini-1.5-pro") || n.contains("gemini-2.5-pro") || n.contains("gemini-2-pro")
                || n.contains("gemini-2.0-pro")) {
            return new ContextDefaults(2_000_000L, 8_192);
        }
        if (n.contains("gemini-1.5-flash") || n.contains("gemini-2.0-flash") || n.contains("gemini-2.5-flash")
                || n.contains("gemini-2-flash")) {
            return new ContextDefaults(1_000_000L, 8_192);
        }
        if (n.contains("gemini")) return new ContextDefaults(1_000_000L, 8_192);

        // Meta Llama family
        if (n.contains("llama-3") || n.contains("llama3")) return new ContextDefaults(128_000L, 4_096);
        if (n.contains("llama-2") || n.contains("llama2")) return new ContextDefaults(4_096L, 2_048);

        // Mistral family
        if (n.contains("mistral-large") || n.contains("mixtral")) return new ContextDefaults(32_768L, 4_096);
        if (n.contains("mistral")) return new ContextDefaults(32_768L, 4_096);

        // Amazon Titan / Nova (Bedrock)
        if (n.contains("nova")) return new ContextDefaults(300_000L, 5_120);
        if (n.contains("titan")) return new ContextDefaults(32_000L, 4_096);

        // Common local/Ollama tags
        if (n.contains("qwen")) return new ContextDefaults(32_768L, 4_096);
        if (n.contains("phi")) return new ContextDefaults(128_000L, 4_096);
        if (n.contains("gemma")) return new ContextDefaults(8_192L, 2_048);

        // ── Provider fallback when the name is unrecognised ──
        if (provider != null) {
            switch (provider) {
                case ANTHROPIC: return new ContextDefaults(200_000L, 4_096);
                case GOOGLE:    return new ContextDefaults(1_000_000L, 8_192);
                case OPENAI:
                case AZURE_OPENAI: return new ContextDefaults(128_000L, 4_096);
                case BEDROCK:   return new ContextDefaults(128_000L, 4_096);
                case OLLAMA:    return new ContextDefaults(8_192L, 2_048);
                default:        return FALLBACK;
            }
        }
        return FALLBACK;
    }
}
