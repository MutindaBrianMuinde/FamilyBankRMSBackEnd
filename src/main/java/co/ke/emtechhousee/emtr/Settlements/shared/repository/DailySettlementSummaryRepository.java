package co.ke.emtechhousee.emtr.Settlements.shared.repository;

import co.ke.emtechhousee.emtr.Settlements.shared.model.DailySettlementSummary;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface DailySettlementSummaryRepository extends JpaRepository<DailySettlementSummary, Long> {

    Optional<DailySettlementSummary> findByGlMaintenance_IdAndSettlementDate(
            Long glMaintenanceId,
            Date settlementDate);

    Optional<DailySettlementSummary> findFirstByModuleType_IdAndSettlementDate(
            Long moduleTypeId,
            Date settlementDate);

    List<DailySettlementSummary> findByGlMaintenance_IdOrderBySettlementDateDesc(
            Long glMaintenanceId);

    List<DailySettlementSummary> findByGlMaintenance_IdAndSettlementDateBetweenOrderBySettlementDateAsc(
            Long glMaintenanceId,
            Date from,
            Date to);

    void deleteAllByModuleTypeAndSettlementDate(ModuleType moduleType, Date settlementDate);
}
