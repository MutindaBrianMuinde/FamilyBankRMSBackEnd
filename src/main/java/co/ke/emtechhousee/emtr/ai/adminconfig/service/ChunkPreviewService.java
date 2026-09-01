package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ChunkPreviewDtos.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chunks an uploaded document according to a chosen strategy and holds the result server-side
 * so the browser only ever loads lightweight chunk metadata (Section 10.x).
 *
 * <h3>Why server-side storage?</h3>
 * A large document can produce thousands of chunks with large bodies. Returning every body to
 * the browser would bloat the page and risk crashing the tab. Instead we keep the full preview
 * in a short-lived in-memory store keyed by {@code previewId}; the browser fetches a single
 * chunk's body only when the user opens the detail modal.
 *
 * <p>Previews are ephemeral: entries expire after {@link #TTL} and are evicted lazily on access
 * plus opportunistically on each new upload. This is a preview aid, not durable storage.
 */
@Service
@Slf4j
public class ChunkPreviewService {

    /** How long a stored preview is retained before eviction. */
    private static final Duration TTL = Duration.ofMinutes(30);

    /** Hard cap on chunks materialised per preview, protecting the server from pathological inputs. */
    private static final int MAX_CHUNKS = 5000;

    /** Max upload size accepted for preview (10 MB). Larger files are rejected with a clear message. */
    private static final long MAX_BYTES = 10L * 1024 * 1024;

    private final Map<String, StoredPreview> store = new ConcurrentHashMap<>();

    private record StoredPreview(PreviewResult result, List<PreviewChunkDetail> details, Instant createdAt) {}

    // ══════════════════════════════════════════════════════════════════════════
    // Public API
    // ══════════════════════════════════════════════════════════════════════════

    public PreviewResult preview(MultipartFile file, String strategy, Integer headingLevel,
                                 Integer fixedSize, Integer overlap, String delimiter,
                                 Boolean keepDelimiter, String regex) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("No file provided for preview.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("File is too large to preview (max 10 MB).");
        }

        evictExpired();

        String content;
        try {
            content = new String(file.getBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read the uploaded file: " + e.getMessage());
        }

        String type = (strategy == null || strategy.isBlank()) ? "HEADING" : strategy.toUpperCase();
        List<Section> sections = switch (type) {
            case "FIXED_LENGTH", "RECURSIVE" -> fixedLength(content, orDefault(fixedSize, 300), orDefault(overlap, 20));
            case "DELIMITER" -> delimiter(content, delimiter == null ? "\n\n" : delimiter, Boolean.TRUE.equals(keepDelimiter));
            case "REGEX" -> regex(content, regex == null ? "\\n#{1,6}\\s" : regex, Boolean.TRUE.equals(keepDelimiter));
            default -> heading(content, orDefault(headingLevel, 2));
        };

        String fileName = file.getOriginalFilename() == null ? "document" : file.getOriginalFilename();
        String previewId = UUID.randomUUID().toString();

        List<PreviewChunkSummary> summaries = new ArrayList<>(sections.size());
        List<PreviewChunkDetail> details = new ArrayList<>(sections.size());
        long totalChars = 0;
        long totalTokens = 0;

        for (int i = 0; i < sections.size(); i++) {
            Section s = sections.get(i);
            int chars = s.body.length();
            int tokens = Math.max(1, chars / 4); // rough heuristic: ~4 chars/token
            totalChars += chars;
            totalTokens += tokens;
            String id = previewId + ":" + i;
            summaries.add(new PreviewChunkSummary(id, i + 1, s.title, s.breadcrumb, chars, tokens));
            details.add(new PreviewChunkDetail(id, i + 1, s.title, s.breadcrumb, chars, tokens, s.body));
        }

        String summary = summaryFor(type, headingLevel, fixedSize, overlap, delimiter, keepDelimiter, regex);
        PreviewResult result = new PreviewResult(
                previewId, fileName, type, summary, summaries.size(), totalChars, totalTokens, summaries);

        store.put(previewId, new StoredPreview(result, details, Instant.now()));
        log.info("Stored chunk preview {} for '{}' — {} chunk(s), {} chars", previewId, fileName, summaries.size(), totalChars);
        return result;
    }

    public PreviewChunkDetail getChunk(String previewId, String chunkId) {
        StoredPreview sp = store.get(previewId);
        if (sp == null || isExpired(sp)) {
            store.remove(previewId);
            throw new NoSuchElementException("Preview expired or not found. Re-upload the document to preview again.");
        }
        return sp.details().stream()
                .filter(d -> d.id().equals(chunkId))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Chunk not found in preview: " + chunkId));
    }

    /** Free a preview once the user leaves the screen (optional, TTL also handles it). */
    public void discard(String previewId) {
        store.remove(previewId);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Chunking strategies
    // ══════════════════════════════════════════════════════════════════════════

    private record Section(String title, String breadcrumb, String body) {}

    /** Split on Markdown headings up to the given level (1–6). Content before the first heading is kept as a preamble. */
    private List<Section> heading(String content, int level) {
        int lvl = Math.min(6, Math.max(1, level));
        Pattern p = Pattern.compile("^#{1," + lvl + "}[ \\t]+(.+?)[ \\t]*$", Pattern.MULTILINE);
        Matcher m = p.matcher(content);

        List<Integer> starts = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        while (m.find()) {
            starts.add(m.start());
            titles.add(m.group(1).trim());
        }

        List<Section> out = new ArrayList<>();
        if (starts.isEmpty()) {
            if (!content.isBlank()) out.add(new Section("(whole document)", "", content.trim()));
            return out;
        }
        // Preamble before the first heading
        if (starts.get(0) > 0) {
            String pre = content.substring(0, starts.get(0)).trim();
            if (!pre.isEmpty()) out.add(new Section("(preamble)", "", pre));
        }
        for (int i = 0; i < titles.size() && out.size() < MAX_CHUNKS; i++) {
            int start = starts.get(i);
            int end = (i + 1 < starts.size()) ? starts.get(i + 1) : content.length();
            String body = content.substring(start, end).trim();
            out.add(new Section(titles.get(i), "H≤" + lvl + " › " + titles.get(i), body));
        }
        return out;
    }

    /** Fixed-length windows over the raw text with character overlap. */
    private List<Section> fixedLength(String content, int size, int overlap) {
        int sz = Math.max(50, size);
        int ov = Math.max(0, Math.min(overlap, sz - 1));
        int step = Math.max(1, sz - ov);
        List<Section> out = new ArrayList<>();
        int total = content.length();
        int idx = 1;
        for (int start = 0; start < total && out.size() < MAX_CHUNKS; start += step, idx++) {
            int end = Math.min(total, start + sz);
            String body = content.substring(start, end).trim();
            if (body.isEmpty()) continue;
            out.add(new Section("Chunk " + idx, "chars " + start + "–" + end, body));
            if (end >= total) break;
        }
        return out;
    }

    /** Split on a literal delimiter string. */
    private List<Section> delimiter(String content, String delim, boolean keep) {
        String d = delim.isEmpty() ? "\n\n" : delim;
        List<Section> out = new ArrayList<>();
        int idx = 1, from = 0, pos;
        while ((pos = content.indexOf(d, from)) >= 0 && out.size() < MAX_CHUNKS) {
            String body = content.substring(from, keep ? pos + d.length() : pos).trim();
            if (!body.isEmpty()) out.add(new Section("Segment " + idx++, "delimiter split", body));
            from = pos + d.length();
        }
        String tail = content.substring(from).trim();
        if (!tail.isEmpty() && out.size() < MAX_CHUNKS) out.add(new Section("Segment " + idx, "delimiter split", tail));
        return out;
    }

    /** Split on a regular expression (used as a delimiter between segments). */
    private List<Section> regex(String content, String pattern, boolean keep) {
        List<Section> out = new ArrayList<>();
        Pattern p;
        try {
            p = Pattern.compile(pattern, Pattern.MULTILINE);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid regular expression: " + e.getMessage());
        }
        Matcher m = p.matcher(content);
        int idx = 1, from = 0;
        while (m.find() && out.size() < MAX_CHUNKS) {
            int cut = keep ? m.end() : m.start();
            if (cut <= from) continue;
            String body = content.substring(from, cut).trim();
            if (!body.isEmpty()) out.add(new Section("Segment " + idx++, "regex split", body));
            from = m.end();
        }
        String tail = content.substring(from).trim();
        if (!tail.isEmpty() && out.size() < MAX_CHUNKS) out.add(new Section("Segment " + idx, "regex split", tail));
        return out;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════════════

    private int orDefault(Integer v, int d) {
        return v == null ? d : v;
    }

    private String summaryFor(String type, Integer headingLevel, Integer fixedSize, Integer overlap,
                              String delimiter, Boolean keepDelimiter, String regex) {
        return switch (type) {
            case "FIXED_LENGTH", "RECURSIVE" -> orDefault(fixedSize, 300) + " chars · " + orDefault(overlap, 20) + " overlap";
            case "DELIMITER" -> "\"" + (delimiter == null ? "\\n\\n" : delimiter) + "\""
                    + (Boolean.TRUE.equals(keepDelimiter) ? " · keep" : "");
            case "REGEX" -> "/" + (regex == null ? "" : regex) + "/"
                    + (Boolean.TRUE.equals(keepDelimiter) ? " · keep" : "");
            default -> "heading level H≤" + orDefault(headingLevel, 2);
        };
    }

    private boolean isExpired(StoredPreview sp) {
        return sp.createdAt().plus(TTL).isBefore(Instant.now());
    }

    private void evictExpired() {
        Instant now = Instant.now();
        store.entrySet().removeIf(e -> e.getValue().createdAt().plus(TTL).isBefore(now));
    }
}
