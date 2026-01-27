package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.TransactionPreference;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface TransactionPrefenceRepository extends JpaRepository<TransactionPreference, Long> {
    @Query("""
            SELECT tp FROM TransactionPreference tp WHERE (:email IS NULL OR tp.email=:email)
            AND(:statusClassificationId IS NULL OR tp.statusClassificationId=:statusClassificationId) AND(:id IS NULL OR tp.id=:id)
            """)
    Page<TransactionPreference> search(
            @Param("email") String email,
            @Param("statusClassificationId") String statusClassificationId,
            @Param("id") Long id,
            Pageable pageable);
}
