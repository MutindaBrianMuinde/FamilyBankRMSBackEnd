package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance.ApprovalStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public interface GlMaintenanceRepository extends JpaRepository<GlMaintenance, Long> {

    List<GlMaintenance> findByStatus(Boolean status);


    @Query("SELECT gl FROM GlMaintenance gl WHERE " +
            "LOWER(gl.glName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(gl.glNumber) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(gl.statementAccountNumber) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<GlMaintenance> search(String keyword, Pageable pageable);

    @Query("""
    SELECT g FROM GlMaintenance g
    LEFT JOIN FETCH g.currencies c
    WHERE g.moduleType.id = :moduleTypeId
    AND g.status = true
    """)
    List<GlMaintenance> findActiveReconciliationGlsManagedUnderModuleType(Long moduleTypeId);

    @Query("""
    SELECT g.id FROM GlMaintenance g
    WHERE g.moduleType.id = :moduleTypeId
    AND g.status = true
    """)
    List<Long> findActiveReconciliationGlIdsManagedUnderModuleType(Long moduleTypeId);

    Page<GlMaintenance> findByApprovalStatus(ApprovalStatus approvalStatus, Pageable pageable);

    @Query("""
    SELECT CASE WHEN COUNT(g) > 0 THEN true ELSE false END
    FROM GlMaintenance g
    WHERE g.moduleType.id = :moduleTypeId
    AND g.status = true
    AND g.flagVarianceAsCharge = true
    """)
    boolean existsActiveGlWithFlagVarianceAsChargeUnderModuleType(Long moduleTypeId);

    @Query("SELECT gl.moduleType.reconType FROM GlMaintenance gl WHERE gl.id = :glMaintenanceId")
    Optional<ReconType> findReconTypeByGlMaintenanceId(Long glMaintenanceId);

    @Query("""
    SELECT g.id
    FROM GlMaintenance g
    WHERE g.moduleType.reconType = :reconType
    AND g.moduleType.status = true
    AND g.status = true
    """)
    Set<Long> findGlIdsUnderGivenReconType(ReconType reconType);

    boolean existsByGlNameIgnoreCaseAndGlNumberAndModuleType_Id(
            String glName,
            String glNumber,
            Long moduleTypeId
    );

    boolean existsByGlNameIgnoreCaseAndGlNumberAndModuleType_IdAndIdNot(
            String glName,
            String glNumber,
            Long moduleTypeId,
            Long id
    );

    @Query("""
    SELECT g FROM GlMaintenance g
    WHERE g.deletedBy IS NULL
    AND g.status = :status
    AND g.approvalStatus = :approvalStatus
    AND (
        LOWER(g.glName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
        LOWER(g.glNumber) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
        LOWER(g.statementAccountNumber) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
        LOWER(g.moduleType.moduleName) LIKE LOWER(CONCAT('%', :keyword, '%'))
    )
""")
    Page<GlMaintenance> searchActiveApproved(
            @Param("keyword") String keyword,
            @Param("approvalStatus") ApprovalStatus approvalStatus,
            @Param("status") Boolean status,
            Pageable pageable
    );

    // Dashboard analytics queries
    @Query("""
        SELECT g.id FROM GlMaintenance g
        WHERE g.moduleType.id IN :moduleTypeIds
        AND g.status = true
    """)
    List<Long> findActiveGlIdsByModuleTypeIds(@Param("moduleTypeIds") List<Long> moduleTypeIds);

    @Query("""
        SELECT g FROM GlMaintenance g
        LEFT JOIN FETCH g.moduleType
        WHERE g.moduleType.id IN :moduleTypeIds
        AND g.status = true
    """)
    List<GlMaintenance> findActiveGlsByModuleTypeIds(@Param("moduleTypeIds") List<Long> moduleTypeIds);
}