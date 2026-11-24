package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

/**
 * The role a configured model plays in the RAG pipeline (Section 10.5/10.6).
 * LLM = chat/generation, EMBEDDING = vectorisation, RERANKER = result re-ranking.
 */
public enum ModelType {
    LLM,
    EMBEDDING,
    RERANKER,
    OCR
}
