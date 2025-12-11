package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.ManualMatchRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;


import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface ManualMatchRequestRepository extends JpaRepository<ManualMatchRequest, Long> {
    List<ManualMatchRequest> findByStatus(ManualMatchRequest.ManualMatchStatus status);

    List<ManualMatchRequest> findByGlMaintenanceAndReconDate(GlMaintenance gl, Date reconDate);

    Page<ManualMatchRequest> findByCreatedByAndStatus(String createdBy, ManualMatchRequest.ManualMatchStatus status, Pageable pageable);

    @Query("SELECT mmr FROM ManualMatchRequest mmr WHERE mmr.status IN :statuses")
    Page<ManualMatchRequest> findByStatusIn(@Param("statuses") List<ManualMatchRequest.ManualMatchStatus> statuses, Pageable pageable);

    @Query("SELECT mmr FROM ManualMatchRequest mmr WHERE mmr.glMaintenance = :gl AND mmr.reconDate = :date AND mmr.status = :status")
    Optional<ManualMatchRequest> findPendingByGlAndDate(
            @Param("gl") GlMaintenance gl,
            @Param("date") Date reconDate,
            @Param("status") ManualMatchRequest.ManualMatchStatus status);

    @Query("SELECT COUNT(mmt) > 0 FROM ManualMatchTransaction mmt " +
            "JOIN mmt.manualMatchRequest mmr " +
            "WHERE mmt.transaction.id IN :transactionIds " +
            "AND mmr.status <> :excludedStatus")
    boolean existsByTransactionIdsAndStatusNot(
            @Param("transactionIds") List<Long> transactionIds,
            @Param("excludedStatus") ManualMatchRequest.ManualMatchStatus excludedStatus);
}
