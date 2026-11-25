package co.ke.emtechhousee.emtr.FloatRecon.repository;

import co.ke.emtechhousee.emtr.FloatRecon.model.FloatReconRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface FloatReconRecordRepository extends JpaRepository<FloatReconRecord, Long> {

    Optional<FloatReconRecord> findByModuleType_IdAndReconDate(Long moduleTypeId, Date reconDate);

    List<FloatReconRecord> findByModuleType_IdOrderByReconDateDesc(Long moduleTypeId);

    @Query("""
            SELECT r FROM FloatReconRecord r
            WHERE r.moduleType.id = :moduleTypeId
              AND (:reconDate IS NULL OR r.reconDate = :reconDate)
              AND (:status IS NULL OR LOWER(r.reconStatus) = LOWER(:status))
            ORDER BY r.reconDate DESC
            """)
    Page<FloatReconRecord> search(@Param("moduleTypeId") Long moduleTypeId,
                                  @Param("reconDate") Date reconDate,
                                  @Param("status") String status,
                                  Pageable pageable);

    @Query("""
            SELECT r FROM FloatReconRecord r
            WHERE r.moduleType.id = :moduleTypeId
              AND LOWER(r.reconStatus) = 'variance'
            ORDER BY r.reconDate DESC
            """)
    List<FloatReconRecord> findVarianceRecords(@Param("moduleTypeId") Long moduleTypeId);

    @Modifying
    @Query("DELETE FROM FloatReconRecord r WHERE r.moduleType.id = :moduleTypeId AND r.reconDate >= :reconDate")
    void deleteByModuleType_IdAndReconDateGreaterThanEqual(@Param("moduleTypeId") Long moduleTypeId,
                                                           @Param("reconDate") Date reconDate);

    @Modifying
    @Query("DELETE FROM FloatReconRecord r WHERE r.moduleType.id = :moduleTypeId AND r.reconDate BETWEEN :startDate AND :endDate")
    void deleteByModuleType_IdAndReconDateBetween(@Param("moduleTypeId") Long moduleTypeId,
                                                   @Param("startDate") Date startDate,
                                                   @Param("endDate") Date endDate);
}

