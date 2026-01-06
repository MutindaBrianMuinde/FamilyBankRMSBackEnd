package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.balances;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceRule;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BalanceRuleRepository extends JpaRepository<BalanceRule, Long> {
}
