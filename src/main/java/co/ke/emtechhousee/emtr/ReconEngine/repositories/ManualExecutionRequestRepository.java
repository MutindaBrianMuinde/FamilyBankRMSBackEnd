package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.ManualExecutionRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;


import java.util.Date;
import java.util.List;

@Repository
public interface ManualExecutionRequestRepository extends JpaRepository<ManualExecutionRequest, Long> {
    List<ManualExecutionRequest> findByStatus(ManualExecutionRequest.ManualMatchStatus status);

    @Query("SELECT mmr FROM ManualExecutionRequest mmr " +
            "WHERE (:glId IS NULL OR mmr.glMaintenance.id = :glId) " +
            "AND (:reconDate IS NULL OR mmr.reconDate = :reconDate) " +
            "AND (:status IS NULL OR mmr.status = :status) " +
            "AND (:action IS NULL OR mmr.action = :action)")
    Page<ManualExecutionRequest> findByFilters(
            @Param("glId") Long glId,
            @Param("reconDate") Date reconDate,
            @Param("status") ManualExecutionRequest.ManualMatchStatus status,
            @Param("action") ManualExecutionRequest.ActionType action,
            Pageable pageable);

    @Query("SELECT COUNT(mmt) > 0 FROM ManualExecutionTransaction mmt " +
            "JOIN mmt.manualMatchRequest mmr " +
            "WHERE mmt.transaction.id IN :transactionIds " +
            "AND mmr.status <> :excludedStatus")
    boolean existsByTransactionIdsAndStatusNot(
            @Param("transactionIds") List<Long> transactionIds,
            @Param("excludedStatus") ManualExecutionRequest.ManualMatchStatus excludedStatus);

    long countByGlMaintenanceIdAndReconDateAndStatusAndAction(Long glMaintenanceId, Date reconDate, ManualExecutionRequest.ManualMatchStatus status, ManualExecutionRequest.ActionType actionType);

}
