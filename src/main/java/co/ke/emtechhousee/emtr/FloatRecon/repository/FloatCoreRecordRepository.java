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

    @Modifying
    @Query("DELETE FROM FloatCoreRecord r WHERE r.moduleType.id = :moduleTypeId AND r.reconDate = :reconDate")
    void deleteByModuleType_IdAndReconDate(@Param("moduleTypeId") Long moduleTypeId,
                                           @Param("reconDate") Date reconDate);

    Optional<FloatCoreRecord> findTopByBranchNameIgnoreCaseAndModuleType_IdAndReconDateOrderByCreatedAtDesc(
            String branchName, Long moduleTypeId, Date reconDate);

    /**
     * Fallback: find the latest core record ever stored for a branch
     * (used when the exact reconDate has no record).
     */
    Optional<FloatCoreRecord> findTopByBranchNameIgnoreCaseAndModuleType_IdOrderByReconDateDescCreatedAtDesc(
            String branchName, Long moduleTypeId);
}

