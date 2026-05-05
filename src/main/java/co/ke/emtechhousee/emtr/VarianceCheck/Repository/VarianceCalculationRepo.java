package co.ke.emtechhousee.emtr.VarianceCheck.Repository;

import co.ke.emtechhousee.emtr.VarianceCheck.DTO.VarianceCalculationDTO;
import co.ke.emtechhousee.emtr.VarianceCheck.Model.VarianceCalculation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Repository
public interface VarianceCalculationRepo extends JpaRepository<VarianceCalculation, Long> {
    void deleteByReconDateAndGlMaintenance_IdIn(LocalDate reconDate, Set<Long> glMaintenanceIds);
    @Query("""
    SELECT new co.ke.emtechhousee.emtr.VarianceCheck.DTO.VarianceCalculationDTO(
        v.id,
        v.reconDate,
        v.glMaintenance.glName,
        v.glMaintenance.glNumber,
        v.glMaintenance.statementAccountNumber,
        v.glMaintenance.currency.currencyName,
        v.prevSourceClosingBal,
        v.prevDestinationClosingBal,
        v.currentSourceClosingBal,
        v.currentDestinationClosingBal,
        v.currentSourceDebits,
        v.currentSourceCredits,
        v.currentDestinationDebits,
        v.currentDestinationCredits,
        v.sourceDebitsCarriedForward,
        v.sourceCreditsCarriedForward,
        v.destinationDebitsCarriedForward,
        v.destinationCreditsCarriedForward,
        v.sourceVariance,
        v.destinationVariance,
        v.netComputedVariance,
        v.hasMTs
    )
    FROM VarianceCalculation v
    JOIN v.glMaintenance g
    JOIN g.currency c
    WHERE v.reconDate = :reconDate
      AND g.id IN :glMaintenanceIds
    ORDER BY v.id
    """)
    Page<VarianceCalculationDTO> findDtoByReconDateAndGlIds(Pageable pageable, LocalDate reconDate, List<Long> glMaintenanceIds);

    @Query("""
    SELECT new co.ke.emtechhousee.emtr.VarianceCheck.DTO.VarianceCalculationDTO(
        v.id,
        v.reconDate,
        v.glMaintenance.glName,
        v.glMaintenance.glNumber,
        v.glMaintenance.statementAccountNumber,
        v.glMaintenance.currency.currencyName,
        v.prevSourceClosingBal,
        v.prevDestinationClosingBal,
        v.currentSourceClosingBal,
        v.currentDestinationClosingBal,
        v.currentSourceDebits,
        v.currentSourceCredits,
        v.currentDestinationDebits,
        v.currentDestinationCredits,
        v.sourceDebitsCarriedForward,
        v.sourceCreditsCarriedForward,
        v.destinationDebitsCarriedForward,
        v.destinationCreditsCarriedForward,
        v.sourceVariance,
        v.destinationVariance,
        v.netComputedVariance,
        v.hasMTs
    )
    FROM VarianceCalculation v
    JOIN v.glMaintenance g
    JOIN g.currency c
    WHERE g.id IN :glMaintenanceIds
    ORDER BY v.id
    """)
    Page<VarianceCalculationDTO> findDtoByGlIds(Pageable pageable, List<Long> glMaintenanceIds);

    boolean existsByReconDateAndGlMaintenance_ModuleType_Id(LocalDate reconDate, Long moduleTypeId);
    void deleteByReconDateAndGlMaintenance_Id(LocalDate reconDate, Long glMaintenanceIds);

}
