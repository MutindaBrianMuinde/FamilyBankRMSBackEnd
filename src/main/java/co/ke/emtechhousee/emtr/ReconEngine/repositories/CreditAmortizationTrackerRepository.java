package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.CreditAmortizationTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface CreditAmortizationTrackerRepository  extends JpaRepository<CreditAmortizationTracker, Long> {
    Optional<CreditAmortizationTracker> findTopByTransactionIdAndReconDateBeforeOrderByReconDateDesc(Long transactionId, Date reconDate);

    @Query("""
    SELECT c
    FROM CreditAmortizationTracker c
    WHERE c.transaction.id = :transactionId
      AND :reconDate >= c.firstSeenDate
      AND :reconDate <= c.lastSeenDate
    """)
    Optional<CreditAmortizationTracker> findByTransactionIdAndReconDateBetween(
            @Param("transactionId") Long transactionId,
            @Param("reconDate") Date reconDate
    );

    List<CreditAmortizationTracker> findByTransaction_GlMaintenanceAndReconDateGreaterThanEqual(
            GlMaintenance gl, Date reconDate);

    Optional<CreditAmortizationTracker> findByTransactionIdAndLastSeenDate(Long transactionId, Date lastSeenDate);


    @Query("SELECT COALESCE(SUM(c.tranAmount), 0) FROM CreditAmortizationTracker c " +
            "WHERE c.transaction.glMaintenance = :gl AND c.transaction.source = :sourceType " +
            "AND c.transaction.tranType = :tranType AND c.reconDate = :reconDate AND LOWER(c.status) IN :statuses")
    BigDecimal sumTranAmountByGlAndSourceAndTranTypeAndReconDateAndStatuses(
            @Param("gl") GlMaintenance gl,
            @Param("sourceType") SourceType sourceType,
            @Param("tranType") String tranType,
            @Param("reconDate") Date reconDate,
            @Param("statuses") List<String> statuses
    );


    @Query("SELECT COALESCE(SUM(CASE WHEN c.transaction.tranType = 'D' THEN -c.tranAmount ELSE c.tranAmount END), 0) " +
            "FROM CreditAmortizationTracker c " +
            "WHERE c.transaction.glMaintenance = :gl AND c.transaction.source = :sourceType " +
            "AND c.reconDate = :reconDate AND LOWER(c.status) IN :statuses")
    BigDecimal sumSignedTranAmountByGlAndSourceAndReconDateAndStatuses(
            @Param("gl") GlMaintenance gl,
            @Param("sourceType") SourceType sourceType,
            @Param("reconDate") Date reconDate,
            @Param("statuses") List<String> statuses
    );


    @Query("SELECT COALESCE(SUM(c.tranAmount), 0) FROM CreditAmortizationTracker c " +
            "WHERE c.transaction.glMaintenance = :gl AND c.transaction.source = :sourceType " +
            "AND c.transaction.tranType = :tranType " +
            "AND :reconDate >= c.firstSeenDate AND :reconDate <= c.lastSeenDate " +
            "AND LOWER(c.status) IN :statuses")
    BigDecimal sumTranAmountByGlAndSourceAndTranTypeAndReconDateWindowAndStatuses(
            @Param("gl") GlMaintenance gl,
            @Param("sourceType") SourceType sourceType,
            @Param("tranType") String tranType,
            @Param("reconDate") Date reconDate,
            @Param("statuses") List<String> statuses
    );

    @Query("SELECT COALESCE(SUM(CASE WHEN c.transaction.tranType = 'D' THEN -c.tranAmount ELSE c.tranAmount END), 0) " +
            "FROM CreditAmortizationTracker c " +
            "WHERE c.transaction.glMaintenance = :gl AND c.transaction.source = :sourceType " +
            "AND :reconDate >= c.firstSeenDate AND :reconDate <= c.lastSeenDate " +
            "AND LOWER(c.status) IN :statuses")
    BigDecimal sumSignedTranAmountByGlAndSourceAndReconDateWindowAndStatuses(
            @Param("gl") GlMaintenance gl,
            @Param("sourceType") SourceType sourceType,
            @Param("reconDate") Date reconDate,
            @Param("statuses") List<String> statuses
    );

    @Query("SELECT c.transaction FROM CreditAmortizationTracker c " +
            "WHERE c.transaction.glMaintenance = :gl AND c.transaction.source = :sourceType " +
            "AND c.reconDate = :reconDate AND LOWER(c.status) IN :statuses " +
            "AND (:tranType IS NULL OR c.transaction.tranType = :tranType)")
    List<Transactions> findTransactionsByGlAndSourceAndReconDateAndStatuses(
            @Param("gl") GlMaintenance gl,
            @Param("sourceType") SourceType sourceType,
            @Param("reconDate") Date reconDate,
            @Param("statuses") List<String> statuses,
            @Param("tranType") String tranType
    );
}
