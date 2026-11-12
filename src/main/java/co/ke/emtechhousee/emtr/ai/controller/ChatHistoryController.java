package co.ke.emtechhousee.emtr.ai.controller;

import co.ke.emtechhousee.emtr.ai.rag.conversation.ChatSessionService;
import co.ke.emtechhousee.emtr.ai.rag.conversation.ChatSessionService.ChatSessionDto;
import co.ke.emtechhousee.emtr.ai.rag.conversation.ChatSessionService.TurnDto;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/ai/chat-history")
@RequiredArgsConstructor
@Slf4j
public class ChatHistoryController {

    private final ChatSessionService chatSessionService;

    // ── List / search sessions ────────────────────────────────────────────────

    @GetMapping
    public ResponseEntity<ApiResponse<?>> listSessions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String keyword) {
        User user = getCurrentUser();
        Pageable pageable = PageRequest.of(page, size);
        Page<ChatSessionDto> result = (keyword != null && !keyword.isBlank())
                ? chatSessionService.searchSessions(user.getId(), keyword, pageable)
                : chatSessionService.listSessions(user.getId(), pageable);
        return ResponseEntity.ok(ResponseBuilder.paged(result));
    }

    // ── Full turn history (session restoration) ───────────────────────────────

    @GetMapping("/{conversationId}")
    public ResponseEntity<ApiResponse<List<TurnDto>>> getTurns(
            @PathVariable String conversationId) {
        User user = getCurrentUser();
        try {
            List<TurnDto> turns = chatSessionService.restoreSessionContext(conversationId, user.getId());
            return ResponseEntity.ok(ResponseBuilder.success(turns, "Turns retrieved"));
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(castFailure(ResponseBuilder.failure("Access denied", HttpStatus.FORBIDDEN)));
        }
    }

    // ── Session metadata only ─────────────────────────────────────────────────

    @GetMapping("/{conversationId}/meta")
    public ResponseEntity<ApiResponse<ChatSessionDto>> getSessionMeta(
            @PathVariable String conversationId) {
        User user = getCurrentUser();
        try {
            Optional<ChatSessionDto> dto = chatSessionService.getSession(conversationId, user.getId());
            if (dto.isEmpty()) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(castFailure(ResponseBuilder.failure("Conversation not found", HttpStatus.NOT_FOUND)));
            }
            return ResponseEntity.ok(ResponseBuilder.success(dto.get(), "Session metadata retrieved"));
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(castFailure(ResponseBuilder.failure("Access denied", HttpStatus.FORBIDDEN)));
        }
    }

    // ── Rename session ────────────────────────────────────────────────────────

    @PatchMapping("/{conversationId}/title")
    public ResponseEntity<ApiResponse<Void>> renameSession(
            @PathVariable String conversationId,
            @RequestBody RenameRequest body) {
        User user = getCurrentUser();
        try {
            chatSessionService.renameSession(conversationId, user.getId(), body.title());
            return ResponseEntity.ok(ResponseBuilder.success(null, "Session renamed"));
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(castFailure(ResponseBuilder.failure("Access denied", HttpStatus.FORBIDDEN)));
        }
    }

    // ── Delete session ────────────────────────────────────────────────────────

    @DeleteMapping("/{conversationId}")
    public ResponseEntity<ApiResponse<Void>> deleteSession(
            @PathVariable String conversationId) {
        User user = getCurrentUser();
        try {
            chatSessionService.deleteSession(conversationId, user.getId());
            return ResponseEntity.ok(ResponseBuilder.success(null, "Session deleted"));
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(castFailure(ResponseBuilder.failure("Access denied", HttpStatus.FORBIDDEN)));
        }
    }

    // ── Logout cleanup ────────────────────────────────────────────────────────

    @PostMapping("/logout-cleanup")
    public ResponseEntity<ApiResponse<Void>> logoutCleanup() {
        User user = getCurrentUser();
        chatSessionService.bulkDeleteUserSessions(user.getId());
        return ResponseEntity.ok(ResponseBuilder.success(null, "Session data cleared"));
    }

    // ── Session restoration after login ───────────────────────────────────────

    @GetMapping("/restore-latest")
    public ResponseEntity<ApiResponse<ChatSessionService.SessionRestoreDto>> restoreLatest() {
        User user = getCurrentUser();
        Optional<ChatSessionService.SessionRestoreDto> dto =
                chatSessionService.restoreLatestSession(user.getId());
        if (dto.isEmpty()) {
            return ResponseEntity.ok(ResponseBuilder.success(null, "No prior session found"));
        }
        return ResponseEntity.ok(ResponseBuilder.success(dto.get(), "Session restored"));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private User getCurrentUser() {
        return (User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    @SuppressWarnings("unchecked")
    private <T> ApiResponse<T> castFailure(ApiResponse<?> r) {
        return (ApiResponse<T>) r;
    }

    public record RenameRequest(String title) {}
}
