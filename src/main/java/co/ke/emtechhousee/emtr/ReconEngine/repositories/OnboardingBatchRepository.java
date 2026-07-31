package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.OnboardingBatchResponse;
import co.ke.emtechhousee.emtr.ReconEngine.enums.OnboardingStatus;
import co.ke.emtechhousee.emtr.ReconEngine.models.OnboardingBatch;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.Modifying;



import java.time.LocalDateTime;

public interface OnboardingBatchRepository extends JpaRepository<OnboardingBatch, Long> {

    boolean existsByFileHashAndModuleType_IdAndGlMaintenance_IdAndStatus(
            String fileHash, Long moduleTypeId, Long glMaintenanceId, OnboardingStatus status);

    @Query("""
        select new co.ke.emtechhousee.emtr.ReconEngine.dtos.OnboardingBatchResponse(
            b.id, b.fileName, mt.moduleName, gl.glName, b.totalRecords, b.totalDebit, b.totalCredit,
            b.status, b.startedAt, b.completedAt, b.failureReason)
        from OnboardingBatch b
        join b.moduleType mt
        join b.glMaintenance gl
        """)
    Page<OnboardingBatchResponse> findAllOnboarded(Pageable pageable);

   @Query("""
        select new co.ke.emtechhousee.emtr.ReconEngine.dtos.OnboardingBatchResponse(
            b.id, b.fileName, mt.moduleName, gl.glName, b.totalRecords, b.totalDebit, b.totalCredit,
            b.status, b.startedAt, b.completedAt, b.failureReason)
        from OnboardingBatch b
        join b.moduleType mt
        join b.glMaintenance gl
        where (
                :search is null
                or lower(b.fileName)     like lower(concat('%', cast(:search as string), '%'))
                or lower(mt.moduleName)  like lower(concat('%', cast(:search as string), '%'))
                or lower(gl.glName)      like lower(concat('%', cast(:search as string), '%'))
                or lower(b.status)      like lower(concat('%', cast(:search as string), '%'))
              )
          """)
    Page<OnboardingBatchResponse> search(@Param("search") String search, Pageable pageable);

    void deleteAllByModuleType_Id(Long moduleTypeId);

    @Transactional
    @Modifying
    @Query("""
        delete from OnboardingBatch b
        where b.glMaintenance.id = :glMaintenanceId
        """)
    int deleteByGlMaintenanceId(@Param("glMaintenanceId") Long glMaintenanceId);

}