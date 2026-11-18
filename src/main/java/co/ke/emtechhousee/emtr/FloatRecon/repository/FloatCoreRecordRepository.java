package co.ke.emtechhousee.emtr.FloatRecon.repository;

import co.ke.emtechhousee.emtr.FloatRecon.model.FloatCoreRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface FloatCoreRecordRepository extends JpaRepository<FloatCoreRecord, Long> {

    List<FloatCoreRecord> findByModuleType_IdAndReconDate(Long moduleTypeId, Date reconDate);

    /** Date-safe query: casts both sides to DATE string to avoid timezone/temporal mismatches. */
    @Query(nativeQuery = true, value = """
            SELECT * FROM float_core_record
            WHERE module_type_id = :moduleTypeId
              AND CAST(recon_date AS DATE) = CAST(:reconDate AS DATE)
            """)
    List<FloatCoreRecord> findByModuleIdAndDate(@Param("moduleTypeId") Long moduleTypeId,
                                                @Param("reconDate") String reconDate);

    @Modifying
    @Query("DELETE FROM FloatCoreRecord r WHERE r.moduleType.id = :moduleTypeId AND r.reconDate = :reconDate")
    void deleteByModuleType_IdAndReconDate(@Param("moduleTypeId") Long moduleTypeId,
                                           @Param("reconDate") Date reconDate);

    @Modifying
    @Query("DELETE FROM FloatCoreRecord r WHERE r.moduleType.id = :moduleTypeId AND r.reconDate >= :reconDate")
    void deleteByModuleType_IdAndReconDateGreaterThanEqual(@Param("moduleTypeId") Long moduleTypeId,
                                                           @Param("reconDate") Date reconDate);

    @Modifying
    @Query("DELETE FROM FloatCoreRecord r WHERE r.moduleType.id = :moduleTypeId AND r.reconDate BETWEEN :startDate AND :endDate")
    void deleteByModuleType_IdAndReconDateBetween(@Param("moduleTypeId") Long moduleTypeId,
                                                   @Param("startDate") Date startDate,
                                                   @Param("endDate") Date endDate);

    /** Find by branch code for a specific module and date */
    Optional<FloatCoreRecord> findTopByBranchCodeAndModuleType_IdAndReconDateOrderByCreatedAtDesc(
            Integer branchCode, Long moduleTypeId, Date reconDate);

    /** Fallback: find the latest core record ever stored for a branch code */
    Optional<FloatCoreRecord> findTopByBranchCodeAndModuleType_IdOrderByReconDateDescCreatedAtDesc(
            Integer branchCode, Long moduleTypeId);

    /** Legacy: find by branch name for backward compatibility */
    Optional<FloatCoreRecord> findTopByBranchNameIgnoreCaseAndModuleType_IdAndReconDateOrderByCreatedAtDesc(
            String branchName, Long moduleTypeId, Date reconDate);

    /** Legacy fallback: find by branch name */
    Optional<FloatCoreRecord> findTopByBranchNameIgnoreCaseAndModuleType_IdOrderByReconDateDescCreatedAtDesc(
            String branchName, Long moduleTypeId);
}

