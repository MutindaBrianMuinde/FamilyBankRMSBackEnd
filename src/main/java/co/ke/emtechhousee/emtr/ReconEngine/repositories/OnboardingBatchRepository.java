package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.OnboardingBatchResponse;
import co.ke.emtechhousee.emtr.ReconEngine.enums.OnboardingStatus;
import co.ke.emtechhousee.emtr.ReconEngine.models.OnboardingBatch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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
        where (:fileName is null or lower(b.fileName) like lower(concat('%', cast(:fileName as string), '%')))
          and (:moduleName is null or lower(mt.moduleName) like lower(concat('%', cast(:moduleName as string), '%')))
          and (:glMaintenance is null or lower(gl.glName) like lower(concat('%', cast(:glMaintenance as string), '%')))
          and (cast(:status as string) is null or b.status = :status)
          and (cast(:fromDate as timestamp) is null or b.startedAt >= :fromDate)
          and (cast(:toDate as timestamp) is null or b.startedAt <= :toDate)
        """)
    Page<OnboardingBatchResponse> search(
            @Param("fileName") String fileName,
            @Param("moduleName") String moduleName,
            @Param("glMaintenance") String glMaintenance,
            @Param("status") OnboardingStatus status,
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate") LocalDateTime toDate,
            Pageable pageable);
   
}