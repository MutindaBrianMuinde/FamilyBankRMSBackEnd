package co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.DTO.ReconMgtData;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface ReconMgtRepo extends JpaRepository<ReconMgt, Long> {
    List<ReconMgt> findTopByModuleType_IdAndReconDateOrderByIdDesc(
            Long moduleTypeId,
            Date reconDate
    );

    List<ReconMgt> findByModuleType_IdOrderByReconDateDesc(Long moduleTypeId);

    List<ReconMgt> findByModuleType_IdAndStatusAndReconDateBetween(
            Long moduleTypeId, ReconMgtStatus status, Date startDate, Date endDate);

    @Query("""
        SELECT r FROM ReconMgt r
        WHERE r.moduleType.id IN :moduleTypeIds
          AND r.status = :status
          AND r.reconDate = (
              SELECT MAX(r2.reconDate) FROM ReconMgt r2
              WHERE r2.moduleType.id = r.moduleType.id
                AND r2.status = :status
          )
        """)
    List<ReconMgt> findLatestByModuleTypeIdInAndStatus(
            @Param("moduleTypeIds") List<Long> moduleTypeIds,
            @Param("status") ReconMgtStatus status);

    @Query("SELECT MAX(r.reconDate) FROM ReconMgt r " +
            "WHERE r.moduleType = :moduleType " +
            "AND r.session.sessionOrder = :lastSessionOrder " +
            "AND r.status = :status " +
            "AND r.reconDate < :reconDate")
    Optional<Date> findMostRecentFullyCompletedDay(
            @Param("moduleType") ModuleType moduleType,
            @Param("lastSessionOrder") int lastSessionOrder,
            @Param("status") ReconMgtStatus status,
            @Param("reconDate") Date reconDate);

    @Query("""
    SELECT r
    FROM ReconMgt r
    WHERE (:moduleTypeId IS NULL OR r.moduleType.id = :moduleTypeId)
      AND (:sessionId IS NULL OR r.session.id = :sessionId)
      AND (:reconDate IS NULL OR r.reconDate = :reconDate)
    """)
        Page<ReconMgt> findByModuleTypeIdAndReconDateNullable(
                @Param("moduleTypeId") Long moduleTypeId,
                @Param("sessionId") Long sessionId,
                @Param("reconDate") Date reconDate,
                Pageable pageable
        );

    @Query("""
    SELECT rm FROM ReconMgt rm
    LEFT JOIN rm.session s
    JOIN rm.moduleType mt
    WHERE (:moduleTypeId IS NULL OR mt.id = :moduleTypeId)
      AND (:sessionId IS NULL OR s.id = :sessionId)
      AND (CAST(:reconDate AS date) IS NULL OR rm.reconDate = :reconDate)
      AND (
        :query IS NULL OR :query = '' OR
        LOWER(COALESCE(rm.initiatedBy, '')) LIKE LOWER(CONCAT('%', :query, '%')) OR
        LOWER(COALESCE(mt.moduleName, '')) LIKE LOWER(CONCAT('%', :query, '%')) OR
        LOWER(COALESCE(s.sessionName, '')) LIKE LOWER(CONCAT('%', :query, '%'))
      )
""")
    Page<ReconMgt> searchByFilters(
            @Param("query") String query,
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("sessionId") Long sessionId,
            @Param("reconDate") Date reconDate,
            Pageable pageable
    );


    Optional<ReconMgt> findByModuleTypeAndReconDateAndStatus(ModuleType moduleType, Date reconDate, ReconMgtStatus status);
    Optional<ReconMgt> findByModuleTypeAndReconDate(ModuleType moduleType, Date reconDate);
    Optional<ReconMgt> findByModuleTypeAndStatus(ModuleType moduleType, ReconMgtStatus status);
// change status to ReconMgtStatus
    Optional<ReconMgt> findTopByModuleTypeAndStatusTrueOrderByReconDateDesc(ModuleType moduleType);

    Optional<ReconMgt> findByModuleTypeAndStatusAndReconDate(ModuleType moduleType, ReconMgtStatus status, Date reconDate);

    Boolean existsByReconDateAndModuleType(Date reconDate, ModuleType moduleType);
    Boolean existsByModuleType(ModuleType moduleType);
    Boolean existsByModuleTypeAndStatus(ModuleType moduleType, ReconMgtStatus status);

    Optional<ReconMgt> findTopByModuleType_IdAndStatusOrderByReconDateDesc(
            Long moduleTypeId,
            ReconMgtStatus status
    );

    /** Most recent completed run for a module on or before :reconDate — used to show "last initiated date" as of a given viewing date. */
    Optional<ReconMgt> findTopByModuleType_IdAndStatusAndReconDateLessThanEqualOrderByReconDateDesc(
            Long moduleTypeId,
            ReconMgtStatus status,
            Date reconDate
    );

    Optional<ReconMgt> findTopByModuleType_IdAndStatusAndReconDateLessThanOrderByReconDateDesc(
            Long moduleTypeId,
            ReconMgtStatus status,
            Date reconDate
    );

    Optional<ReconMgt> findTopByModuleType_IdAndStatusAndSession_IdAndReconDateLessThanOrderByReconDateDesc(
            Long moduleTypeId,
            ReconMgtStatus status,
            Long sessionId,
            Date reconDate
    );

    /** Most recent run of any status for a module on or before :reconDate — used to surface retry count / failure reason for the latest attempt. */
    Optional<ReconMgt> findTopByModuleType_IdAndReconDateLessThanEqualOrderByReconDateDescCreatedAtDesc(
            Long moduleTypeId,
            Date reconDate
    );

    Optional<ReconMgt> findTopByModuleType_IdAndStatusOrderByReconDateAsc(Long moduleTypeId, ReconMgtStatus status);



    Page<ReconMgtData> findByModuleType_Id(Long moduleTypeId, Pageable pageable);


    void deleteReconMgtByModuleType_IdAndReconDateGreaterThanEqualAndStatus(Long moduleTypeId, Date reconDate, ReconMgtStatus status);
    void deleteReconMgtByModuleType_IdAndReconDateGreaterThanEqualAndSession_Id(Long moduleTypeId, Date reconDate, Long sessionId);


    ReconMgt findTopByModuleTypeIdAndReconDateAndSessionOrderByCreatedAtDesc(
            Long moduleTypeId, Date reconDate, ModuleSession session);

    ReconMgt findTopByModuleTypeIdAndReconDateAndSessionIsNullOrderByCreatedAtDesc(
            Long moduleTypeId, Date reconDate);

    Optional<ReconMgt> findByModuleTypeAndStatusAndReconDateAndSession(ModuleType moduleType, ReconMgtStatus reconMgtStatus, Date reconDate, ModuleSession session);

    boolean existsByModuleTypeAndSessionAndStatus(ModuleType moduleType, ModuleSession session, ReconMgtStatus status);

    Optional<ReconMgt> findTopByModuleType_IdAndStatusAndSession_IdOrderByReconDateDesc(Long id, ReconMgtStatus reconMgtStatus, Long id1);


    @Query("""
    SELECT COUNT(r) > 0
    FROM ReconMgt r
    WHERE r.reconDate = :reconDate
      AND r.moduleType.id = :moduleTypeId
      AND r.session.id = :sessionId
      AND r.status = 'COMPLETED'
""")
    boolean existsByReconDateAndModuleType_IdAndSession_Id(@Param("reconDate") Date reconDate, @Param("moduleTypeId") Long moduleTypeId, @Param("sessionId") Long sessionId);

    boolean existsByReconDateAndModuleTypeAndSession_SessionOrderLessThanAndStatus(Date reconDate, ModuleType moduleType, Integer sessionOrder, ReconMgtStatus reconMgtStatus);

    boolean existsByReconDateAndModuleTypeAndStatus(Date previousDate, ModuleType moduleType, ReconMgtStatus reconMgtStatus);

    boolean existsByReconDateAndModuleTypeAndSession_SessionOrderAndStatus(Date reconDate, ModuleType moduleType, Integer sessionOrder, ReconMgtStatus reconMgtStatus);
    Optional<ReconMgt> findTopByModuleType_IdAndStatusOrderByReconDateDescSessionIdDesc(
            Long moduleTypeId, ReconMgtStatus status
    );

    List<ReconMgt> findTop2ByModuleType_IdAndStatusOrderByReconDateDesc(Long moduleTypeId, ReconMgtStatus status);

    List<ReconMgt> findByModuleType_IdAndStatusOrderByReconDateDesc(Long moduleTypeId, ReconMgtStatus status, Pageable pageable);

    List<ReconMgt> findTop2ByModuleType_IdAndStatusOrderByReconDateDescSessionIdDesc(Long moduleTypeId, ReconMgtStatus status);

    List<ReconMgt> findAllByStatus(ReconMgtStatus status);

    // Dashboard analytics queries
    @Query("""
        SELECT MAX(r.reconDate) FROM ReconMgt r
        WHERE r.moduleType.id IN :moduleIds
        AND r.status = 'COMPLETED'
    """)
    Optional<Date> findLatestReconDateByModuleIds(@Param("moduleIds") List<Long> moduleIds);

    @Query("""
        SELECT DISTINCT r.reconDate FROM ReconMgt r
        WHERE r.moduleType.id IN :moduleIds
        AND r.status = 'COMPLETED'
        ORDER BY r.reconDate DESC
    """)
    List<Date> findDistinctReconDatesByModuleIds(@Param("moduleIds") List<Long> moduleIds);

    /** Module type IDs with a COMPLETED ReconMgt run on :reconDate — i.e. "initiated" for that date. */
    @Query("SELECT DISTINCT r.moduleType.id FROM ReconMgt r WHERE r.reconDate = :reconDate AND r.status = 'COMPLETED'")
    List<Long> findModuleTypeIdsWithReconDate(@Param("reconDate") Date reconDate);
}
