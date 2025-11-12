package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Repositories;

import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.GlobalRollbackRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface GlobalRollbackRequestRepository extends JpaRepository<GlobalRollbackRequest, Long>, JpaSpecificationExecutor<GlobalRollbackRequest> {
    Page<GlobalRollbackRequest> findByGlMaintenanceId(Long glMaintenanceId, Pageable pageable);}