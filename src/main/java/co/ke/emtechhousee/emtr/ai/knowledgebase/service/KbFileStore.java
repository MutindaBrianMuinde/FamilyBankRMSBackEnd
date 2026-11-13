package co.ke.emtechhousee.emtr.ai.knowledgebase.service;

import co.ke.emtechhousee.emtr.ai.config.AiProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Stores uploaded knowledge-base source files on a persistent volume outside the repo, so the
 * corpus can be re-chunked / re-embedded (on a chunking or embedding-model change) without
 * asking users to re-upload.
 *
 * <p>The root is {@code ai.kb.storage-dir}. Files are addressed by a caller-provided relative
 * path (typically derived from {@code docId}); all access is confined to the storage root to
 * prevent path traversal.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class KbFileStore {

    private final AiProperties aiProperties;
    private Path root;

    @PostConstruct
    void init() {
        String dir = aiProperties.getKb() == null ? null : aiProperties.getKb().getStorageDir();
        if (dir == null || dir.isBlank()) {
            throw new IllegalStateException(
                    "ai.kb.storage-dir is not configured. Set AI_KB_DIR / ai.kb.storage-dir to a persistent path outside the repo.");
        }
        this.root = Paths.get(dir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
            log.info("KB file store initialised at {}", root);
        } catch (IOException e) {
            throw new IllegalStateException("Could not create KB storage directory: " + root + " — " + e.getMessage(), e);
        }
    }

    /** Absolute storage root. */
    public Path root() {
        return root;
    }

    /**
     * Persist file bytes under {@code relativePath} (creating parent dirs), returning the
     * normalised relative path actually stored (for recording in the document registry).
     */
    public String write(String relativePath, byte[] bytes) {
        Path target = resolve(relativePath);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
            return root.relativize(target).toString().replace('\\', '/');
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write KB file " + relativePath, e);
        }
    }

    /** Read a stored file as UTF-8 text. */
    public String readString(String relativePath) {
        Path target = resolve(relativePath);
        try {
            return Files.readString(target, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read KB file " + relativePath, e);
        }
    }

    public boolean exists(String relativePath) {
        return Files.exists(resolve(relativePath));
    }

    /** Delete a stored file if present; ignores missing files. */
    public void delete(String relativePath) {
        try {
            Files.deleteIfExists(resolve(relativePath));
        } catch (IOException e) {
            log.warn("Could not delete KB file {}: {}", relativePath, e.getMessage());
        }
    }

    /** List all stored files (relative paths) under the root. */
    public List<String> listAll() {
        List<String> out = new ArrayList<>();
        if (!Files.isDirectory(root)) return out;
        try (var stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile)
                    .forEach(p -> out.add(root.relativize(p).toString().replace('\\', '/')));
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to list KB files under " + root, e);
        }
        return out;
    }

    /** Resolve a relative path against the root, refusing anything that escapes it. */
    private Path resolve(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new IllegalArgumentException("Relative path is required.");
        }
        Path resolved = root.resolve(relativePath).normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalArgumentException("Path escapes KB storage root: " + relativePath);
        }
        return resolved;
    }
}
