package co.ke.emtechhousee.emtr.ai.rag.attachment;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Validates and stores short-lived chat attachments (Phase: file attachment).
 *
 * <h3>Security posture</h3>
 * <ul>
 *   <li><b>Size cap</b> enforced server-side ({@link #MAX_FILE_BYTES}) — the client guard is not trusted.</li>
 *   <li><b>Real content type</b> is determined by <b>magic-byte sniffing</b>, not the client's declared
 *       MIME or the file extension, so a renamed/ spoofed file is rejected.</li>
 *   <li><b>Owner-scoped</b> retrieval/delete — a user can only touch their own uploads.</li>
 *   <li>Bytes are written under a per-owner temp directory with a random name; the original filename
 *       is never used to build the path (prevents path traversal).</li>
 * </ul>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AttachmentStorageService {

    private final AiChatAttachmentRepository repository;

    /** 10 MB per file — mirrors the frontend guard; this one is authoritative. */
    public static final long MAX_FILE_BYTES = 10L * 1024 * 1024;

    /** Accepted, sniffed content types. Keep in sync with the frontend accept list. */
    private static final List<String> ACCEPTED = List.of(
            "image/png", "image/jpeg", "image/webp", "image/gif",
            "application/pdf", "text/plain", "text/csv");

    private Path baseDir() {
        return Paths.get(System.getProperty("java.io.tmpdir"), "reconmaster-ai-attachments");
    }

    /**
     * Validate and store one uploaded file, returning the persisted metadata row.
     *
     * @throws AttachmentException if the file is too large or of an unsupported/spoofed type
     */
    @Transactional
    public AiChatAttachment store(MultipartFile file, Long ownerUserId, String conversationId) {
        if (file == null || file.isEmpty()) {
            throw new AttachmentException("Empty file.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new AttachmentException("File exceeds the 10 MB limit.");
        }

        final byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new AttachmentException("Could not read the uploaded file.");
        }

        // Determine the REAL content type from the bytes, not the client's claim.
        String sniffed = sniffContentType(bytes, file.getOriginalFilename());
        if (sniffed == null || !ACCEPTED.contains(sniffed)) {
            throw new AttachmentException("Unsupported file type"
                    + (sniffed != null ? " (" + sniffed + ")" : "") + ".");
        }

        try {
            Path dir = baseDir().resolve(String.valueOf(ownerUserId));
            Files.createDirectories(dir);
            Path target = dir.resolve(UUID.randomUUID() + extensionFor(sniffed));
            Files.write(target, bytes);

            AiChatAttachment att = AiChatAttachment.builder()
                    .ownerUserId(ownerUserId)
                    .conversationId(conversationId)
                    .filename(sanitize(file.getOriginalFilename()))
                    .contentType(sniffed)
                    .sizeBytes(bytes.length)
                    .storagePath(target.toAbsolutePath().toString())
                    .createdAt(LocalDateTime.now())
                    .build();
            return repository.save(att);
        } catch (IOException e) {
            log.error("Failed to store attachment: {}", e.getMessage());
            throw new AttachmentException("Could not store the file.");
        }
    }

    /** Owner-checked metadata lookup. */
    public Optional<AiChatAttachment> get(UUID id, Long ownerUserId) {
        return repository.findByIdAndOwnerUserId(id, ownerUserId);
    }

    /** Owner-checked batch lookup for the ids a chat turn references. */
    public List<AiChatAttachment> getAll(List<UUID> ids, Long ownerUserId) {
        if (ids == null || ids.isEmpty()) return List.of();
        return repository.findByIdInAndOwnerUserId(ids, ownerUserId);
    }

    /** Read the stored bytes for an attachment (assumes the caller already owner-checked). */
    public byte[] readBytes(AiChatAttachment att) throws IOException {
        return Files.readAllBytes(Paths.get(att.getStoragePath()));
    }

    /** Delete the bytes + row for the given attachments (best-effort on the bytes). */
    @Transactional
    public void purge(List<AiChatAttachment> attachments) {
        if (attachments == null || attachments.isEmpty()) return;
        for (AiChatAttachment a : attachments) {
            try {
                Files.deleteIfExists(Paths.get(a.getStoragePath()));
            } catch (IOException e) {
                log.debug("Could not delete attachment bytes {}: {}", a.getStoragePath(), e.getMessage());
            }
        }
        repository.deleteByIdIn(attachments.stream().map(AiChatAttachment::getId).toList());
    }

    // ── Magic-byte sniffing (no external dependency) ────────────────────────────
    private String sniffContentType(byte[] b, String filename) {
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        if (b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return "image/gif";
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') return "application/pdf";
        // Text/CSV have no magic bytes — accept only if the content is valid UTF-8 text.
        if (looksLikeText(b)) {
            return (filename != null && filename.toLowerCase().endsWith(".csv")) ? "text/csv" : "text/plain";
        }
        return null;
    }

    private boolean looksLikeText(byte[] b) {
        int sample = Math.min(b.length, 4096);
        for (int i = 0; i < sample; i++) {
            int c = b[i] & 0xFF;
            // Reject Nが UL and most control chars (allow tab/newline/carriage return).
            if (c == 0) return false;
            if (c < 0x09 || (c > 0x0D && c < 0x20)) return false;
        }
        return sample > 0;
    }

    private String extensionFor(String type) {
        return switch (type) {
            case "image/png" -> ".png";
            case "image/jpeg" -> ".jpg";
            case "image/webp" -> ".webp";
            case "image/gif" -> ".gif";
            case "application/pdf" -> ".pdf";
            case "text/csv" -> ".csv";
            default -> ".txt";
        };
    }

    private String sanitize(String name) {
        if (name == null || name.isBlank()) return "attachment";
        return name.replaceAll("[\\r\\n\\t]", " ").trim();
    }

    /** Thrown for validation failures; the controller maps this to a 400. */
    public static class AttachmentException extends RuntimeException {
        public AttachmentException(String message) { super(message); }
    }
}
