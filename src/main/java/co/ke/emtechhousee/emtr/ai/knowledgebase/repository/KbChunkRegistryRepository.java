package co.ke.emtechhousee.emtr.ai.knowledgebase.repository;

import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface KbChunkRegistryRepository extends JpaRepository<KbChunkRegistry, UUID> {

    Optional<KbChunkRegistry> findByDocIdAndSection(String docId, String section);

    List<KbChunkRegistry> findByDocId(String docId);

    List<KbChunkRegistry> findByDocIdAndActiveTrue(String docId);

    long countByEmbeddingModelNot(String embeddingModel);
}
