package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.CreditAmortizationMovement;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

public interface CreditAmortizationMovementRepository extends JpaRepository<CreditAmortizationMovement, Long> {

    List<CreditAmortizationMovement> findByGlMaintenanceAndDebitRefInAndMovementDateBetween(
            GlMaintenance glMaintenance, List<String> debitRefs, Date startDate, Date endDate);

    List<CreditAmortizationMovement> findByGlMaintenanceAndDebitRefInAndMovementDateBetweenAndSessionId(
            GlMaintenance glMaintenance, List<String> debitRefs, Date startDate, Date endDate, Long sessionId);

    // Used by rollback: everything a given day's recon run applied against a debit, so it
    // can be undone — restore the debit's balance and unmatch the credit that applied it.
    List<CreditAmortizationMovement> findByGlMaintenanceAndMovementDateGreaterThanEqualOrderByMovementDateDesc(
            GlMaintenance glMaintenance, Date movementDate);

    List<CreditAmortizationMovement> findByGlMaintenanceAndMovementDateGreaterThanEqualAndSessionIdOrderByMovementDateDesc(
            GlMaintenance glMaintenance, Date movementDate, Long sessionId);

    // "As of the start of beforeDate" — only applications strictly before that date count,
    // so a debit's balance for a report dated D reflects what it carried INTO D, not what
    // D's own recon run then amortized off it.
    @Query("SELECT COALESCE(SUM(c.appliedAmount), 0) FROM CreditAmortizationMovement c " +
            "WHERE c.debitRef = :debitRef AND c.movementDate < :beforeDate")
    BigDecimal sumAppliedAmountForDebitBefore(@Param("debitRef") String debitRef, @Param("beforeDate") Date beforeDate);
}
