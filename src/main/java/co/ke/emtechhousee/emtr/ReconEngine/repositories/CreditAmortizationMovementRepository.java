package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.CreditAmortizationMovement;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Date;
import java.util.List;

public interface CreditAmortizationMovementRepository extends JpaRepository<CreditAmortizationMovement, Long> {

    List<CreditAmortizationMovement> findByGlMaintenanceAndDebitRefInAndMovementDateBetween(
            GlMaintenance glMaintenance, List<String> debitRefs, Date startDate, Date endDate);

    List<CreditAmortizationMovement> findByGlMaintenanceAndDebitRefInAndMovementDateBetweenAndSessionId(
            GlMaintenance glMaintenance, List<String> debitRefs, Date startDate, Date endDate, Long sessionId);
}
