package co.ke.emtechhousee.emtr.Settlements.kra;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Date;
import java.util.Optional;

public interface KraBalanceRepository extends JpaRepository<KraBalances, Long> {
    Optional    <KraBalances> findByTranDate(Date tranDate);
}
