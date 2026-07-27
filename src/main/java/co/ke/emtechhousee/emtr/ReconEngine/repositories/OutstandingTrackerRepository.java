package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.NewOutstandingTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OutstandingTrackerRepository extends JpaRepository<NewOutstandingTracker, Long> {

    Optional<NewOutstandingTracker> findByTransactionAndStatus(Transactions transaction, String status);
}
