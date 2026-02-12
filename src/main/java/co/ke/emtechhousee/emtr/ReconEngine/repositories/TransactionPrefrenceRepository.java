package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.TransactionPreference;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface TransactionPrefrenceRepository extends JpaRepository<TransactionPreference, Long> {
    @Query("""
            SELECT tp FROM TransactionPreference tp WHERE (:email IS NULL OR tp.email=:email)
            AND(:statusClassificationName IS NULL OR tp.statusClassificationName=:statusClassificationName)
                        AND(:id IS NULL OR tp.id=:id)AND (:moduleTypeId IS NULL OR tp.moduleTypeId=:moduleTypeId)
            """)
    Page<TransactionPreference> search(
            @Param("email") String email,
            @Param("moduleTypeId")  Long moduleTypeId,
            @Param("statusClassificationName") String statusClassificationName,
            @Param("id") Long id,
            Pageable pageable);

    Optional<TransactionPreference> findByModuleTypeIdAndStatusClassificationName(Long moduleTypeId, String statusClassificationName);
}
