package co.ke.emtechhousee.emtr.ai.rag.attachment;

import co.ke.emtechhousee.emtr.Auth.User.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Upload endpoint for AI chat attachments (Phase: file attachment).
 *
 * <p>Files travel over plain HTTP multipart — NOT the STOMP chat socket, which has a 64 KB message
 * cap that base64-encoded files would blow past. The chat turn later references the returned
 * {@code attachmentId}s. Everything is scoped to the authenticated uploader.
 */
@RestController
@RequestMapping("/api/v1/ai/attachments")
@RequiredArgsConstructor
@Slf4j
public class AiAttachmentController {

    private final AttachmentStorageService storageService;

    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<?> upload(@RequestParam("files") MultipartFile[] files,
                                    @RequestParam(value = "conversationId", required = false) String conversationId,
                                    Authentication authentication) {
        Long ownerId = ownerId(authentication);
        if (ownerId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "Not authenticated."));
        }
        if (files == null || files.length == 0) {
            return ResponseEntity.badRequest().body(Map.of("message", "No files provided."));
        }

        List<Map<String, Object>> handles = new ArrayList<>();
        try {
            for (MultipartFile file : files) {
                AiChatAttachment saved = storageService.store(file, ownerId, conversationId);
                handles.add(Map.of(
                        "attachmentId", saved.getId().toString(),
                        "name", saved.getFilename() == null ? "" : saved.getFilename(),
                        "type", saved.getContentType(),
                        "size", saved.getSizeBytes()));
            }
        } catch (AttachmentStorageService.AttachmentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
        return ResponseEntity.ok(Map.of("attachments", handles));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable UUID id, Authentication authentication) {
        Long ownerId = ownerId(authentication);
        if (ownerId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Not authenticated."));
        }
        storageService.get(id, ownerId).ifPresent(att -> storageService.purge(List.of(att)));
        return ResponseEntity.ok(Map.of("message", "Deleted."));
    }

    /** Resolve the numeric user id from the authenticated principal (the app's User object). */
    private Long ownerId(Authentication authentication) {
        if (authentication == null) return null;
        Object principal = authentication.getPrincipal();
        if (principal instanceof User u) return u.getId();
        return null;
    }
}
