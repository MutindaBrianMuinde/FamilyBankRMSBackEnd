package co.ke.emtechhousee.emtr.ai.rag.conversation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ConversationTurnRepository extends JpaRepository<ConversationTurn, UUID> {

    /** All turns for a conversation, oldest first. */
    List<ConversationTurn> findByConversationIdOrderBySeqAsc(String conversationId);

    /** Highest seq assigned so far for a conversation, or null if none. */
    @Query("select max(t.seq) from ConversationTurn t where t.conversationId = :cid")
    Long findMaxSeq(@Param("cid") String conversationId);

    /** Delete all turns strictly below the given seq (used after compaction folds them into a summary). */
    @Modifying
    @Query("delete from ConversationTurn t where t.conversationId = :cid and t.seq < :seq")
    int deleteByConversationIdAndSeqBefore(@Param("cid") String conversationId, @Param("seq") long seq);

    /** Delete an entire conversation. */
    @Modifying
    @Query("delete from ConversationTurn t where t.conversationId = :cid")
    int deleteByConversationId(@Param("cid") String conversationId);

    /** Backfill: associate all existing turns for a conversationId with a userId. */
    @Modifying
    @Query("update ConversationTurn t set t.userId = :userId where t.conversationId = :cid and t.userId is null")
    int backfillUserId(@Param("cid") String conversationId, @Param("userId") Long userId);
}
