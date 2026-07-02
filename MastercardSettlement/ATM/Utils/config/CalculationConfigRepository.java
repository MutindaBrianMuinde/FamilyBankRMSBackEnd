package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CalculationConfigRepository extends JpaRepository<CalculationConfig, Long> {
    Optional<CalculationConfig> findByCalculationKey(String calculationKey);
    List<CalculationConfig> findByActiveTrue();
    List<CalculationConfig> findByEntryDirectionAndActiveTrue(CalculationConfig.EntryDirection entryDirection);
    List<CalculationConfig> findByResultTypeAndActiveTrue(CalculationConfig.ResultType resultType);
}
