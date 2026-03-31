package co.ke.emtechhousee.emtr.globaldraft;

import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface DraftsRepository extends JpaRepository<DraftTable, Long> {
    Optional<DraftTable> findByEntityId(@NonNull Long entityId);

    @Query("""
            SELECT df FROM DraftTable df WHERE(:entityId IS NULL OR df.entityId=:entityId)
            AND (:updatedData IS NULL OR df.updatedData =:updatedData)
            """)
     Page<DraftTable> searchDrafts(@Param("entityId") String entityId,
                                   @Param("updatedData") UpdateRecordsType updatedData,
                                   Pageable pageable);

    Page<DraftTable> findByEntityId(@NonNull Long entityId, Pageable pageable);
}
