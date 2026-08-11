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

}
