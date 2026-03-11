package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.balances;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.TransactionFilter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repository interface for TransactionFilter entity
 */
@Repository
public interface TransactionFilterRepository extends JpaRepository<TransactionFilter, Long> {

    /**
     * Find all transaction filters by balance rule ID
     */
    @Query("SELECT tf FROM TransactionFilter tf WHERE tf.balanceRule.id = :balanceRuleId ORDER BY tf.priority ASC")
    List<TransactionFilter> findByBalanceRuleId(@Param("balanceRuleId") Long balanceRuleId);

    /**
     * Find enabled transaction filters by balance rule ID
     */
    @Query("SELECT tf FROM TransactionFilter tf WHERE tf.balanceRule.id = :balanceRuleId AND tf.enabled = true ORDER BY tf.priority ASC")
    List<TransactionFilter> findEnabledByBalanceRuleId(@Param("balanceRuleId") Long balanceRuleId);

    /**
     * Delete all transaction filters for a balance rule
     */
    void deleteByBalanceRuleId(Long balanceRuleId);
}
