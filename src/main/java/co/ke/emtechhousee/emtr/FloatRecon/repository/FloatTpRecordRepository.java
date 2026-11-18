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

    /** Date-safe query: casts both sides to DATE string to avoid timezone/temporal mismatches. */
    @Query(nativeQuery = true, value = """
            SELECT * FROM float_tp_record
            WHERE module_type_id = :moduleTypeId
              AND CAST(recon_date AS DATE) = CAST(:reconDate AS DATE)
            """)
    List<FloatTpRecord> findByModuleIdAndDate(@Param("moduleTypeId") Long moduleTypeId,
                                              @Param("reconDate") String reconDate);

    Optional<FloatTpRecord> findByStoreShortCodeIgnoreCaseAndModuleType_IdAndReconDate(
            String storeShortCode, Long moduleTypeId, Date reconDate);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            DELETE FROM float_tp_record
            WHERE module_type_id = :moduleTypeId
              AND CAST(recon_date AS DATE) = CAST(:reconDate AS DATE)
            """)
    void deleteByModuleType_IdAndReconDate(@Param("moduleTypeId") Long moduleTypeId,
                                           @Param("reconDate") Date reconDate);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            DELETE FROM float_tp_record
            WHERE module_type_id = :moduleTypeId
              AND CAST(recon_date AS DATE) >= CAST(:reconDate AS DATE)
            """)
    void deleteByModuleType_IdAndReconDateGreaterThanEqual(@Param("moduleTypeId") Long moduleTypeId,
                                                           @Param("reconDate") Date reconDate);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            DELETE FROM float_tp_record 
            WHERE module_type_id = :moduleTypeId 
              AND CAST(recon_date AS DATE) BETWEEN CAST(:startDate AS DATE) AND CAST(:endDate AS DATE)
            """)
    void deleteByModuleType_IdAndReconDateBetween(@Param("moduleTypeId") Long moduleTypeId,
                                                   @Param("startDate") Date startDate,
                                                   @Param("endDate") Date endDate);

    Optional<FloatTpRecord> findTopByStoreShortCodeAndModuleType_IdAndReconDateOrderByCreatedAtDesc(
            String storeShortCode, Long moduleTypeId, Date reconDate);

    /**
     * Fallback: find the latest TP record ever stored for a store code
     * (used when the exact reconDate has no record).
     */
    Optional<FloatTpRecord> findTopByStoreShortCodeAndModuleType_IdOrderByReconDateDescCreatedAtDesc(
            String storeShortCode, Long moduleTypeId);
}

