package co.ke.emtechhousee.emtr.ai.adminconfig.dto;

import java.util.List;

/**
 * DTOs for the upload-based chunk-preview flow (Section 10.x).
 *
 * <p>The browser uploads a document plus a chunking configuration; the backend chunks it and
 * stores the result server-side under a short-lived {@code previewId}. Only lightweight chunk
 * <em>metadata</em> is returned to the browser so extremely large documents (thousands of
 * chunks, large bodies) never load their full content into the page. The full body of a single
 * chunk is fetched on demand when the user opens the detail modal.
 */
public final class ChunkPreviewDtos {

    private ChunkPreviewDtos() {}

    /** One row in the preview list — no chunk body, just enough to render the list. */
    public record PreviewChunkSummary(
            String id,
            int index,
            String section,
            String breadcrumb,
            int chars,
            int tokens) {}

    /** Returned after upload. Carries the list metadata + the id used to fetch chunk bodies. */
    public record PreviewResult(
            String previewId,
            String fileName,
            String strategy,
            String summary,
            int totalChunks,
            long totalChars,
            long totalTokens,
            List<PreviewChunkSummary> chunks) {}

    /** Full detail for a single chunk, fetched on demand by the modal. */
    public record PreviewChunkDetail(
            String id,
            int index,
            String section,
            String breadcrumb,
            int chars,
            int tokens,
            String content) {}
}
