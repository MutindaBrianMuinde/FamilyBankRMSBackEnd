package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository;


import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface GlMaintenanceRepository extends JpaRepository<GlMaintenance, Long> {
    List<GlMaintenance> findByStatus(Boolean status);
    List<GlMaintenance> findBySubsidiaryId(Long subsidiaryId);
}