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

    Optional<CreditAmortizationTracker> findTopByTransactionIdAndReconDateLessThanEqualOrderByReconDateDesc(Long transactionId, Date asOfDate);


    Optional<CreditAmortizationTracker> findByTransactionIdAndReconDate(Long transactionId, Date reconDate);

    // Rollback cleanup: every tracker row written for this GL on this exact date, regardless
    // of source/status/tranType — a rolled-back day's snapshots are all invalid, not just the
    // ones tied to a ledger movement (a record can get a tracker row on a day it was simply
    // carried forward unchanged).
    List<CreditAmortizationTracker> findByTransaction_GlMaintenanceAndReconDate(GlMaintenance gl, Date reconDate);

    // Direct total for a single credit/debit side — raw, unsigned (matches how
    // sumTransactionsByCreditDebit reads tran_amount when a creditDebit filter is active).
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

    // Combined credit+debit total, sign-flipped per row (debits negative) — matches
    // toSignedAmount's convention for the no-creditDebit-filter case.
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

    // The actual record listing for a rendered section — the transactions behind whichever
    // tracker rows match, instead of querying Transactions/the outstanding tracker directly.
    // tranType is optional (pass null for both credit and debit).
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
