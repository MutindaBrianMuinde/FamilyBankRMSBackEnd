package co.ke.emtechhousee.emtr.Summary.Repository;

import co.ke.emtechhousee.emtr.Summary.Models.SummaryConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SummaryConfigRepository extends JpaRepository<SummaryConfig, Long> {

    Optional<SummaryConfig> findByModuleTypeId(Long moduleTypeId);
    Optional<SummaryConfig> findByModuleTypeIdAndSummaryScope(Long moduleTypeId, String summaryScope);
    Optional<SummaryConfig> findByModuleTypeIdAndSummaryScopeAndGlMaintenanceId(Long moduleTypeId, String summaryScope, Long glMaintenanceId);
    java.util.List<SummaryConfig> findAllByModuleTypeIdAndSummaryScope(Long moduleTypeId, String summaryScope);
}
