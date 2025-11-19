package co.ke.emtechhousee.emtr.ReconEngine.Repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TransactionsRepository extends JpaRepository<Transactions, Long> {
}
