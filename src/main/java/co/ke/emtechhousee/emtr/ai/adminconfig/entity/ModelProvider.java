package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

/**
 * Supported AI model providers for the RAG pipeline.
 *
 * <p>Each provider has different authentication and configuration requirements:
 * <ul>
 *   <li><b>OLLAMA</b> — Local models via Ollama server. No API key needed, just baseUrl (defaults to localhost:11434).</li>
 *   <li><b>GOOGLE</b> — Google Gemini models. Requires apiKey from Google AI Studio.</li>
 *   <li><b>OPENAI</b> — OpenAI models (GPT-4o, etc.) or OpenAI-compatible servers (vLLM, LMStudio). Requires apiKey; baseUrl optional for compatible servers.</li>
 *   <li><b>ANTHROPIC</b> — Anthropic Claude models via direct API. Requires apiKey. Chat only (no embedding).</li>
 *   <li><b>BEDROCK</b> — AWS Bedrock unified API for Claude, Titan, Nova, Llama, Mistral. Uses AWS credentials (accessKey, secretKey, region).</li>
 *   <li><b>AZURE_OPENAI</b> — Azure-hosted OpenAI models. Requires apiKey and Azure endpoint URL.</li>
 * </ul>
 */
public enum ModelProvider {

    /**
     * Local models served by Ollama.
     * <p>Auth: None (local server)
     * <p>Required: baseUrl (defaults to http://localhost:11434)
     * <p>Supports: Chat + Embedding
     */
    OLLAMA,

    /**
     * Google Gemini models via Google AI Studio or Vertex AI.
     * <p>Auth: API key from Google AI Studio
     * <p>Required: apiKey
     * <p>Supports: Chat + Embedding
     */
    GOOGLE,

    /**
     * OpenAI models (GPT-4o, text-embedding-3-small, etc.) or OpenAI-compatible servers.
     * <p>Auth: API key
     * <p>Required: apiKey; Optional: baseUrl (for compatible servers like vLLM, Ollama OpenAI endpoint)
     * <p>Supports: Chat + Embedding
     */
    OPENAI,

    /**
     * Anthropic Claude models via direct API.
     * <p>Auth: API key from Anthropic Console
     * <p>Required: apiKey
     * <p>Supports: Chat only (Anthropic does not offer embedding models)
     */
    ANTHROPIC,

    /**
     * AWS Bedrock unified API.
     * <p>Provides access to Claude, Titan, Nova, Llama, Mistral models via AWS infrastructure.
     * <p>Auth: AWS credentials (accessKey, secretKey, optionally sessionToken)
     * <p>Required: awsAccessKey, awsSecretKey, awsRegion
     * <p>Supports: Chat + Embedding (via Titan or Cohere)
     */
    BEDROCK,

    /**
     * Azure-hosted OpenAI models.
     * <p>Auth: Azure API key + endpoint URL
     * <p>Required: apiKey, baseUrl (Azure endpoint)
     * <p>Supports: Chat + Embedding
     */
    AZURE_OPENAI
}
