package co.ke.emtechhousee.emtr.ai.rag.attachment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AiChatAttachmentRepository extends JpaRepository<AiChatAttachment, UUID> {

    /** Owner-checked single lookup — never load an attachment without confirming the owner. */
    Optional<AiChatAttachment> findByIdAndOwnerUserId(UUID id, Long ownerUserId);

    /** Owner-checked batch lookup for the ids referenced by a chat turn. */
    List<AiChatAttachment> findByIdInAndOwnerUserId(List<UUID> ids, Long ownerUserId);

    /** Rows older than the cutoff — used by the TTL purge. */
    List<AiChatAttachment> findByCreatedAtBefore(LocalDateTime cutoff);

    @Modifying
    @Query("delete from AiChatAttachment a where a.id in :ids")
    void deleteByIdIn(@Param("ids") List<UUID> ids);
}
