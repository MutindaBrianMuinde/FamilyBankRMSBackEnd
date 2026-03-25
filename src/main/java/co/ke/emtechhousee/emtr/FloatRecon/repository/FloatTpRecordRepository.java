package co.ke.emtechhousee.emtr.FloatRecon.repository;

import co.ke.emtechhousee.emtr.FloatRecon.model.FloatTpRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface FloatTpRecordRepository extends JpaRepository<FloatTpRecord, Long> {

    List<FloatTpRecord> findByModuleType_IdAndReconDate(Long moduleTypeId, Date reconDate);

    Optional<FloatTpRecord> findByStoreShortCodeIgnoreCaseAndModuleType_IdAndReconDate(
            String storeShortCode, Long moduleTypeId, Date reconDate);

    @Modifying
    @Query("DELETE FROM FloatTpRecord r WHERE r.moduleType.id = :moduleTypeId AND r.reconDate = :reconDate")
    void deleteByModuleType_IdAndReconDate(@Param("moduleTypeId") Long moduleTypeId,
                                           @Param("reconDate") Date reconDate);

    Optional<FloatTpRecord> findTopByStoreShortCodeAndModuleType_IdAndReconDateOrderByCreatedAtDesc(
            String storeShortCode, Long moduleTypeId, Date reconDate);

    /**
     * Fallback: find the latest TP record ever stored for a store code
     * (used when the exact reconDate has no record).
     */
    Optional<FloatTpRecord> findTopByStoreShortCodeAndModuleType_IdOrderByReconDateDescCreatedAtDesc(
            String storeShortCode, Long moduleTypeId);
}

