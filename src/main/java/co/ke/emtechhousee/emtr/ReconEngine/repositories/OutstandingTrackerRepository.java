package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.NewOutstandingTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface OutstandingTrackerRepository extends JpaRepository<NewOutstandingTracker, Long> {

    Optional<NewOutstandingTracker> findByTransactionAndStatus(Transactions transaction, String status);

    List<NewOutstandingTracker> findByTransaction(Transactions transaction);

    @Modifying
    @Query("DELETE FROM NewOutstandingTracker ot " +
            "WHERE ot.transaction = :transaction " +
            "AND FUNCTION('date', ot.firstSeenDate) = :targetLocalDate")
    void deleteByTransactionAndFirstSeenDate(
            @Param("transaction") Transactions transaction,
            @Param("targetLocalDate") LocalDate targetLocalDate);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            DELETE FROM new_transaction_outstanding_tracker tracker
            USING transactions transaction_record
            WHERE tracker.transaction_id = transaction_record.id
              AND transaction_record.module_type_id = :moduleTypeId
              AND tracker.first_seen_date >= :rollbackDate
            """, nativeQuery = true)
    int deleteTrackersFirstSeenOnOrAfterModuleRollback(
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("rollbackDate") LocalDate rollbackDate);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE new_transaction_outstanding_tracker tracker
            SET last_seen_date = :previousDate
            FROM transactions transaction_record
            WHERE tracker.transaction_id = transaction_record.id
              AND transaction_record.module_type_id = :moduleTypeId
              AND tracker.first_seen_date < :rollbackDate
              AND tracker.last_seen_date >= :rollbackDate
            """, nativeQuery = true)
    int resetLastSeenDateAfterModuleRollback(
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("rollbackDate") LocalDate rollbackDate,
            @Param("previousDate") LocalDate previousDate);

}
