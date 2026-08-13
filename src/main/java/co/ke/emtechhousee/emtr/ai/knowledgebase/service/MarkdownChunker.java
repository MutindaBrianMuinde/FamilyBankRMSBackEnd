package co.ke.emtechhousee.emtr.ai.knowledgebase.service;

import co.ke.emtechhousee.emtr.ai.knowledgebase.model.ChunkDocument;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Splits a Markdown knowledge-base document into chunks — one chunk per H2 heading.
 *
 * <h3>Why H2?</h3>
 * Each {@code ##} section is a self-contained topic (e.g. "Overview", "Configuration Steps").
 * Embedding at this granularity means the vector store can retrieve the exact section
 * that answers a user's question, rather than a large document that may or may not be relevant.
 *
 * <h3>Breadcrumb prepending</h3>
 * Each chunk's embed text is prefixed with a breadcrumb like:
 * {@code "System Configurations > Summary Configurations > Overview"}
 * This gives the embedding model context about where the section lives, which improves
 * retrieval accuracy when similar headings exist across different modules.
 */
@Component
public class MarkdownChunker {

    /** Matches a Markdown H2 heading line: "## Heading Text" */
    private static final Pattern H2_PATTERN =
            Pattern.compile("^##[ \\t]+(.+?)[ \\t]*$", Pattern.MULTILINE);

    /**
     * Parses a Markdown document into an ordered list of chunks (one per H2 section).
     *
     * <p>Content that appears before the first {@code ##} heading (typically the H1 title)
     * is ignored — it is not granular enough to be a useful retrieval unit.
     *
     * @param content      the full text of the Markdown file
     * @param relativePath the file path relative to the knowledge-base root, e.g.
     *                     {@code "system-configurations/summary-configurations.user-guide.md"}.
     *                     Used to derive {@code docId}, {@code module}, {@code feature}, and {@code doc_type}.
     * @return ordered list of {@link ChunkDocument} objects ready for hashing and embedding
     */
    public List<ChunkDocument> chunk(String content, String relativePath) {
        // Normalise Windows back-slashes to forward slashes for consistent parsing
        String normalizedPath = relativePath.replace("\\", "/");
        String docId = normalizedPath.replaceAll("\\.md$", "");
        Map<String, Object> docMeta = deriveMetadata(normalizedPath);
        return extractSections(content, docId, docMeta);
    }

    /**
     * Finds every H2 heading in the document and extracts the text beneath it
     * (up to the next H2 or end of file) as a standalone chunk.
     *
     * @param content  full document text
     * @param docId    stable document identifier (derived from file path)
     * @param docMeta  module/feature/doc_type metadata for this document
     * @return list of chunks
     */
    private List<ChunkDocument> extractSections(String content, String docId, Map<String, Object> docMeta) {
        List<ChunkDocument> chunks = new ArrayList<>();
        Matcher matcher = H2_PATTERN.matcher(content);

        // Collect all H2 heading positions and their text
        List<Integer> sectionStarts = new ArrayList<>();
        List<String> headings = new ArrayList<>();

        while (matcher.find()) {
            sectionStarts.add(matcher.start());
            headings.add(matcher.group(1).trim());
        }

        for (int i = 0; i < headings.size(); i++) {
            String heading = headings.get(i);

            // The section body runs from this H2 to the start of the next one (or end of file)
            int start = sectionStarts.get(i);
            int end = (i + 1 < sectionStarts.size()) ? sectionStarts.get(i + 1) : content.length();
            String sectionText = content.substring(start, end).trim();

            // Breadcrumb gives the embedding model positional context
            String breadcrumb = buildBreadcrumb(docMeta, heading);

            // embedContent = what gets sent to Ollama/bge-m3
            // rawContent   = what gets SHA-256 hashed for change detection
            String embedContent = breadcrumb + "\n\n" + sectionText;

            // Each chunk carries its own metadata copy so the vector store can filter on it
            Map<String, Object> chunkMeta = new HashMap<>(docMeta);
            chunkMeta.put("section", heading);
            chunkMeta.put("doc_id", docId);

            chunks.add(ChunkDocument.builder()
                    .docId(docId)
                    .section(heading)
                    .rawContent(sectionText)
                    .embedContent(embedContent)
                    .metadata(chunkMeta)
                    .build());
        }

        return chunks;
    }

    /**
     * Derives structured metadata from the file's relative path.
     *
     * <p>Example input:  {@code "system-configurations/summary-configurations.user-guide.md"}<br>
     * Example output:
     * <ul>
     *   <li>{@code module}   → {@code "System Configurations"}</li>
     *   <li>{@code feature}  → {@code "Summary Configurations"}</li>
     *   <li>{@code doc_type} → {@code "user_guide"}</li>
     * </ul>
     *
     * @param relativePath normalised (forward-slash) path relative to knowledge-base root
     * @return metadata map with module, feature, and doc_type keys
     */
    private Map<String, Object> deriveMetadata(String relativePath) {
        Map<String, Object> meta = new LinkedHashMap<>();
        String[] parts = relativePath.split("/");

        // First directory segment = module (e.g. "system-configurations")
        if (parts.length > 0) {
            meta.put("module", toTitleCase(parts[0]));
        }

        // Filename carries both feature and doc_type separated by the first dot
        // e.g. "summary-configurations.user-guide.md"
        //       feature = "summary-configurations", doc_type = "user-guide"
        if (parts.length > 1) {
            String filename = parts[parts.length - 1].replaceAll("\\.md$", "");
            int dotIndex = filename.indexOf('.');

            if (dotIndex >= 0) {
                meta.put("feature", toTitleCase(filename.substring(0, dotIndex)));
                // Convert "user-guide" → "user_guide" so it matches the convention in architecture doc
                meta.put("doc_type", filename.substring(dotIndex + 1).replace("-", "_"));
            } else {
                meta.put("feature", toTitleCase(filename));
                meta.put("doc_type", "unknown");
            }
        }

        return meta;
    }

    /**
     * Builds a human-readable breadcrumb string.
     * Example: {@code "System Configurations > Summary Configurations > Overview"}
     *
     * @param docMeta metadata map containing module and feature keys
     * @param section the H2 heading text
     * @return breadcrumb string
     */
    private String buildBreadcrumb(Map<String, Object> docMeta, String section) {
        return docMeta.getOrDefault("module", "") +
               " > " + docMeta.getOrDefault("feature", "") +
               " > " + section;
    }

    /**
     * Converts a kebab-case string to Title Case.
     * Example: {@code "summary-configurations"} → {@code "Summary Configurations"}
     *
     * @param kebab hyphen-separated string
     * @return title-cased string
     */
    private String toTitleCase(String kebab) {
        return Arrays.stream(kebab.split("-"))
                .map(word -> word.isEmpty() ? word
                        : Character.toUpperCase(word.charAt(0)) + word.substring(1))
                .collect(Collectors.joining(" "));
    }
}
