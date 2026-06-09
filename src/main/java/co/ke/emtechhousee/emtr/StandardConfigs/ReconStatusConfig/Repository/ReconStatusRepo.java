package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ReconStatusRepo extends JpaRepository<ReconStatus, Long> {
    @Query("""
    SELECT DISTINCT r FROM ReconStatus r
    JOIN FETCH r.moduleType m
    LEFT JOIN FETCH r.conditions
    ORDER BY r.id DESC
    """)
    Page<ReconStatus> findAllReconStatuses(Pageable pageable);

    @Query("""
    SELECT DISTINCT r FROM ReconStatus r
    JOIN FETCH r.moduleType m
    LEFT JOIN FETCH r.conditions
    WHERE CAST(r.status AS string) LIKE CONCAT(:status, '%')
    ORDER BY r.id DESC
    """)
    Page<ReconStatus> findAllReconStatuses(Pageable pageable, String status);

    @Query("""
    SELECT DISTINCT r FROM ReconStatus r
    JOIN FETCH r.moduleType m
    LEFT JOIN FETCH r.conditions
    WHERE r.moduleType.id = :moduleTypeId
    ORDER BY r.id DESC
    """)
    Page<ReconStatus> findByModuleType(Pageable pageable, Long moduleTypeId);

    @Query("""
    SELECT DISTINCT r FROM ReconStatus r
    JOIN FETCH r.moduleType m
    LEFT JOIN FETCH r.conditions
    WHERE r.moduleType.id = :moduleTypeId
    AND CAST(r.status AS string) LIKE CONCAT(:status, '%')
    ORDER BY r.id DESC
    """)
    Page<ReconStatus> findByModuleType(Pageable pageable, Long moduleTypeId, String status);

    @Query(value = "SELECT DISTINCT r FROM ReconStatus r LEFT JOIN FETCH r.conditions WHERE r.moduleType.id = :moduleTypeId AND r.isActive = true ORDER BY r.priority ASC")
    List<ReconStatus> findActiveReconStatuses(Long moduleTypeId);

    @Query(value = "SELECT r.statusName FROM ReconStatus r WHERE r.moduleType.id = :moduleTypeId AND r.isCarriedForward = true AND r.isActive = true")
    List<String> findReconStatusesToBeCarriedForward(Long moduleTypeId);

    @Query("""
    SELECT DISTINCT r FROM ReconStatus r
    JOIN FETCH r.moduleType m
    LEFT JOIN FETCH r.conditions c
    WHERE (:status IS NULL OR CAST(r.status AS string) LIKE CONCAT(:status, '%'))
    AND (:searchValue IS NULL OR :searchValue = ''
        OR r.statusName LIKE CONCAT('%', :searchValue, '%')
        OR r.reason LIKE CONCAT('%', :searchValue, '%')
        OR CAST(r.priority AS string) LIKE CONCAT('%', :searchValue, '%')
        OR r.createdBy LIKE CONCAT('%', :searchValue, '%')
        OR r.updatedBy LIKE CONCAT('%', :searchValue, '%')
        OR r.deletedBy LIKE CONCAT('%', :searchValue, '%')
        OR r.restoredBy LIKE CONCAT('%', :searchValue, '%')
        OR r.moduleType.moduleName LIKE CONCAT('%', :searchValue, '%')
        OR c.fieldA LIKE CONCAT('%', :searchValue, '%')
        OR c.operator LIKE CONCAT('%', :searchValue, '%')
        OR c.fieldB LIKE CONCAT('%', :searchValue, '%')
        OR c.literalValue LIKE CONCAT('%', :searchValue, '%')
        OR CAST(c.operationType AS string) LIKE CONCAT('%', :searchValue, '%')
        OR CAST(c.conditionCategory AS string) LIKE CONCAT('%', :searchValue, '%')
        OR CAST(c.sequenceOrder AS string) LIKE CONCAT('%', :searchValue, '%'))
    ORDER BY r.id DESC
    """)
    Page<ReconStatus> search(Pageable pageable, String searchValue, String status);

    @Query("""
    SELECT DISTINCT r.id FROM ReconStatus r
    JOIN r.conditions c
    WHERE LOWER(r.statusName) = LOWER(:statusName)
      AND r.moduleType.id = :moduleTypeId
      AND r.isActive = true
      AND c.conditionCategory = :conditionCategory
    """)
    Optional<Long> findStatusIdByStatusNameAndModuleTypeIdAndConditionCategory(String statusName, Long moduleTypeId, String conditionCategory);
    @Query("""
        SELECT r FROM ReconStatus r
        WHERE r.hasManualMatching = true
          AND r.moduleType.id = :moduleTypeId
        ORDER BY r.id DESC
    """)
    List<ReconStatus> findManualMatchingStatusesByModuleTypeId(Long moduleTypeId);

    @Query("""
                SELECT r FROM ReconStatus r
                JOIN FETCH r.moduleType
                LEFT JOIN FETCH r.conditions
                WHERE r.id = :id
            """)
    Optional<ReconStatus> findByIdWithDetails(Long id);

}
