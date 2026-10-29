package co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Repositories;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.GlobalRollbackRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.ProcessingStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.RequestStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;

@Repository
public interface GlobalRollbackRequestRepository extends JpaRepository<GlobalRollbackRequest, Long>, JpaSpecificationExecutor<GlobalRollbackRequest> {
//    Page<GlobalRollbackRequest> findByGlMaintenanceId(Long glMaintenanceId, Pageable pageable);

    @Query("""
            SELECT r FROM GlobalRollbackRequest r
            where (:requestStatus IS NULL OR r.requestStatus=:requestStatus) AND
            (:dateFrom IS NULL OR r.createdAt>=:dateFrom) AND
            (:dateTo IS null  OR r.createdAt<=:dateTo) AND
            (:reconDateFrom IS NULL OR r.reconDate >=:reconDateFrom)AND
            (:reconDateTo IS NULL OR r.reconDate<=:reconDateTo) AND
            (:requestedBy IS NULL OR r.requestedBy=:requestedBy) AND
            (:verifiedBy IS NULL OR r.verifiedBy=:verifiedBy)AND
            (:verifiedFrom IS NULL OR r.verifiedAt>=:verifiedFrom) AND
            (:verifiedTo IS NULL OR r.verifiedAt<=:verifiedTo)
            
            """)
    Page<GlobalRollbackRequest> search(
            @Param("requestStatus") RequestStatus requestStatus,
            @Param("dateFrom") LocalDateTime dateFrom,
            @Param("dateTo") LocalDateTime dateTo,
            @Param("reconDateFrom") LocalDateTime reconDateFrom,
            @Param("reconDateTo") LocalDateTime reconDateTo,
            @Param("requestedBy") String requestedBy,
            @Param("verifiedBy") String verifiedBy,
            @Param("verifiedFrom") LocalDateTime verifiedFrom,
            @Param("verifiedTo") LocalDateTime verifiedTo,
            Pageable pageable
    );

    Optional<GlobalRollbackRequest> findByModuleTypeAndReconDate(ModuleType moduleType, LocalDate reconDate);

    Optional<Object> findByModuleTypeAndReconDateAndProcessingStatus(ModuleType moduleType, LocalDate reconDate, ProcessingStatus processingStatus);

    Optional<GlobalRollbackRequest> findByModuleTypeAndReconDateAndProcessingStatusAndSessionId(ModuleType moduleType, LocalDate reconDate, ProcessingStatus processingStatus, Long sessionId);

    Optional<GlobalRollbackRequest> findByModuleTypeAndProcessingStatus(ModuleType moduleType, ProcessingStatus processingStatus);

    Optional<GlobalRollbackRequest> findFirstByModuleTypeAndProcessingStatusIn(
            ModuleType moduleType,
            Collection<ProcessingStatus> processingStatuses
    );
}
