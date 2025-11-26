package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public interface GlMaintenanceRepository extends JpaRepository<GlMaintenance, Long> {

    List<GlMaintenance> findByStatus(Boolean status);
    List<GlMaintenance> findBySubsidiaryId(Long subsidiaryId);

    @Query("SELECT gl FROM GlMaintenance gl WHERE " +
            "LOWER(gl.glName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(gl.glNumber) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(gl.statementAccountNumber) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<GlMaintenance> search(String keyword, Pageable pageable);

    @Query("""
    select g from GlMaintenance g
    where g.moduleType.id = :moduleTypeId
    and g.status = true
    and g.processType = co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance.ProcessType.RECONCILIATION
""")
    List<GlMaintenance> findActiveReconciliationGlsManagedUnderModuleType(Long moduleTypeId);


}