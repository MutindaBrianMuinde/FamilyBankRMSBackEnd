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

    /** Count distinct transactions first seen as outstanding on a given date for a module. */
    @Query("SELECT COUNT(DISTINCT ot.transaction.id) FROM NewOutstandingTracker ot " +
            "JOIN ot.transaction t " +
            "WHERE t.glMaintenance.moduleType.id = :moduleId " +
            "AND ot.firstSeenDate = :date " +
            "AND t.lastCheckedDate = :date")
    long countNewOutstandings(@Param("moduleId") Long moduleId, @Param("date") java.util.Date date);

}
