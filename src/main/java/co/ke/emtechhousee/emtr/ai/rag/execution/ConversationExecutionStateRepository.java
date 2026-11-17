package co.ke.emtechhousee.emtr.ai.rag.execution;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ConversationExecutionStateRepository
        extends JpaRepository<ConversationExecutionState, UUID> {

    Optional<ConversationExecutionState> findByConversationId(String conversationId);
}
