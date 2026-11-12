package co.ke.emtechhousee.emtr.ai.rag.conversation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ChatSessionRepository extends JpaRepository<ChatSession, UUID> {

    /** Lookup by conversationId (unique). */
    Optional<ChatSession> findByConversationId(String conversationId);

    /** Active sessions for a user, newest first. */
    Page<ChatSession> findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(Long userId, Pageable pageable);

    /** Full-text title search (case-insensitive LIKE) across a user's active sessions. */
    @Query("""
            select s from ChatSession s
            where s.userId = :userId
              and s.deletedAt is null
              and lower(s.title) like lower(concat('%', :keyword, '%'))
            order by s.updatedAt desc
            """)
    Page<ChatSession> searchByTitle(@Param("userId") Long userId, @Param("keyword") String keyword, Pageable pageable);

    /** Count active sessions for a user (used by retention / quota checks). */
    long countByUserIdAndDeletedAtIsNull(Long userId);

    /** All active conversationIds for a user (used by bulkDeleteUserSessions). */
    @Query("select s.conversationId from ChatSession s where s.userId = :userId and s.deletedAt is null")
    List<String> findConversationIdsByUserId(@Param("userId") Long userId);
}
