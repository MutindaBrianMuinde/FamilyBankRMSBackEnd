package co.ke.emtechhousee.emtr.ai.knowledgebase.repository;

import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbDocumentRegistry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface KbDocumentRegistryRepository extends JpaRepository<KbDocumentRegistry, UUID> {

    Optional<KbDocumentRegistry> findByDocId(String docId);

    boolean existsByDocId(String docId);

    List<KbDocumentRegistry> findBySource(String source);

    List<KbDocumentRegistry> findByStatus(String status);

    List<KbDocumentRegistry> findBySourceAndStatus(String source, String status);

    /** Find all active client documents for listing in admin UI */
    List<KbDocumentRegistry> findBySourceAndStatusOrderByLastIngestedAtDesc(String source, String status);

    /** Count documents by source */
    long countBySource(String source);

    /** Count documents by status */
    long countByStatus(String status);
}
