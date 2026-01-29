package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ManualExecution.DTO.PendingManualMatchDTO;
import co.ke.emtechhousee.emtr.ManualExecution.DTO.TransactionPairResponseDTO;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchStatus;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;


import java.util.Date;
import java.util.List;

@Repository
public interface TransactionsRepository extends JpaRepository<Transactions, Long> {
    @Modifying
    @Query("DELETE FROM Transactions t WHERE t.glMaintenance.id >= :glId AND DATE(t.reconDate) = DATE(:reconDate)")
    void deleteByGlMaintenanceIdAndReconDate(Long glId, java.util.Date reconDate);


    @Query("SELECT t FROM Transactions t " +
            "JOIN t.glMaintenance gl " +
            "JOIN gl.moduleType mt " +
            "WHERE t.source = :sourceType " +
            "AND t.status IN :statuses " +
            "AND t.reconDate < :processingDate " +
            "AND t.matchDate IS NULL " +
            "AND mt.id = :moduleTypeId")
    List<Transactions> findOutstandingItemsByModuleAndStatuses(
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("sourceType") SourceType sourceType,
            @Param("statuses") List<String> statuses,
            @Param("processingDate") Date processingDate);

    @Query("SELECT t FROM Transactions t JOIN FETCH t.glMaintenance WHERE t.glMaintenance.id IN :glIds AND t.status IN :statuses")
    List<Transactions> findByGlMaintenance_IdInAndStatusIn(
            @Param("glIds") List<Long> glIds,
            @Param("statuses") List<String> statuses
    );

    List<Transactions> findByGlMaintenance(GlMaintenance glMaintenance);


    @Query("""
    SELECT t
    FROM Transactions t
    WHERE t.manualMatchStatus = :status
""")
    Page<Transactions> findPendingManualMatches(
            @Param("status") ManualMatchStatus status,
            Pageable pageable
    );

    @Query("""
    SELECT new co.ke.emtechhousee.emtr.ManualExecution.DTO.TransactionPairResponseDTO(
        t.id,

        t.rrn,
        t.tranParticular,
        t.tranType,
        t.tranAmount,

        c.rrn,
        c.tranParticular,
        c.tranType,
        c.tranAmount
    )
    FROM Transactions t
    JOIN Transactions c
        ON c.id = t.correspondingManualMatchTransactionId
    JOIN t.glMaintenance gm
    WHERE t.manualMatchStatus = :status
      AND FUNCTION('DATE_FORMAT', t.reconDate, '%Y-%m-%d') = :reconDate
      AND gm.id IN :glMaintenanceIds
      AND t.id < c.id
""")
    Page<TransactionPairResponseDTO> findPendingManualMatchPairs(
            @Param("status") ManualMatchStatus status,
            @Param("reconDate") String reconDate,
            @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
            Pageable pageable
    );


}
