package co.ke.emtechhousee.emtr.ai.knowledgebase.repository;

import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface KbChunkRegistryRepository extends JpaRepository<KbChunkRegistry, UUID> {

    Optional<KbChunkRegistry> findByDocIdAndSection(String docId, String section);

    List<KbChunkRegistry> findByDocId(String docId);

    List<KbChunkRegistry> findByDocIdAndActiveTrue(String docId);

    /** Counts active rows whose embedding model differs from the one currently configured. */
    long countByActiveTrueAndEmbeddingModelNot(String embeddingModel);

    /** Total active rows (have live vectors in pgvector). */
    long countByActiveTrue();

    /** Total inactive rows (sections removed from source files). */
    long countByActiveFalse();

    /** Delete all chunk registry entries for a document (used during migration re-ingestion). */
    @Modifying
    void deleteByDocId(String docId);
}
