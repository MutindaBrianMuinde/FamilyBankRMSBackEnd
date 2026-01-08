package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.balances;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BalanceConfigRepository extends JpaRepository<BalanceConfig, Long> {
}
