package co.ke.emtechhousee.emtr.Utils.GLBalances.Repo;


 import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
 import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
 import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
 import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
 import org.springframework.data.repository.query.Param;
 import org.springframework.stereotype.Repository;

 import java.util.Date;
 import java.util.List;
 import java.util.Optional;


@Repository
public interface GLBalanceRepository extends JpaRepository<GLBalance, Long> {
    Page<GLBalance> findByManuallyInsertedTrue(Pageable pageable);
    Page<GLBalance> findByManuallyInsertedTrueAndApprovalStatus(GLBalance.ApprovalStatus approvalStatus, Pageable pageable);

    Optional<GLBalance> findByIdAndManuallyInsertedTrue(Long id);

    Optional<GLBalance> findTopByGlMaintenance_IdAndSourceTypeAndReconDateLessThanOrderByReconDateDesc(Long glMaintenanceId, SourceType sourceType, Date before);

    Optional<GLBalance> findFirstByGlAccountAndSourceType(String glAccount, SourceType sourceType);
    Optional<GLBalance> findTopByGlMaintenance_IdAndSourceTypeAndFileTypeAndTagAndReconDateLessThanOrderByReconDateDesc(Long glMaintenanceId, SourceType sourceType, String fileType, String tag, Date reconDate);
    @Query("SELECT DISTINCT b FROM GLBalance b WHERE b.glMaintenance.id = :glId AND b.sourceType = :sourceType AND (b.fileType IS NOT NULL OR b.tag IS NOT NULL)")
    List<GLBalance> findDistinctFileIdentitiesByGlMaintenance_IdAndSourceType(@Param("glId") Long glId, @Param("sourceType") SourceType sourceType);

    Optional<GLBalance> findTopByGlMaintenance_IdAndSourceTypeAndFileConfig_IdAndReconDateLessThanOrderByReconDateDesc(Long glMaintenanceId, SourceType sourceType, Long fileConfigId, Date reconDate);

    Optional<GLBalance> findTopByGlMaintenance_IdAndSourceTypeAndFileTypeAndTagLikeAndReconDateLessThanOrderByReconDateDesc(Long glMaintenanceId, SourceType sourceType, String fileType, String tag, Date reconDate);


    void deleteByGlMaintenance_IdAndReconDate(Long glId,Date reconDate);
    void deleteByGlMaintenance_IdAndReconDateAndSession_Id(Long glId,Date reconDate,Long sessionId);

    Optional<GLBalance> findByGlMaintenance_IdAndReconDateAndSourceType(Long glMaintenanceId, Date reconDate, SourceType sourceType);
    Optional<GLBalance> findByGlMaintenance_IdAndReconDateAndSourceTypeAndSession_Id(Long glMaintenanceId, Date reconDate, SourceType sourceType, Long sessionId);
    @Query("SELECT g FROM GLBalance g WHERE g.glMaintenance.id = :glId AND g.sourceType = :sourceType ORDER BY g.reconDate DESC LIMIT 1")
    Optional<GLBalance> findLastBalanceBySourceType(Long glId, SourceType sourceType);

    @Query("""
       SELECT g FROM GLBalance g
       WHERE g.glAccount = :glAccount
       AND DATE(g.reconDate) = DATE(:reconDate)
       AND LOWER(REPLACE(g.customSource, ' ', '')) = LOWER(REPLACE(:customSource, ' ', ''))
       """)
    Optional<GLBalance> findByGlAccountAndReconDateAndCustomSourceIgnoreCase(
            @Param("glAccount") String glAccount,
            @Param("reconDate") Date reconDate,
            @Param("customSource") String customSource
    );

    @Query("""
       SELECT g FROM GLBalance g
       WHERE g.glAccount = :glAccount
       AND DATE(g.reconDate) = DATE(:reconDate)
       AND LOWER(REPLACE(g.customSource, ' ', '')) = LOWER(REPLACE(:customSource, ' ', ''))
       AND g.session.id = :sessionId
       """)
    Optional<GLBalance> findByGlAccountAndReconDateAndCustomSourceIgnoreCaseAndSessionId(
            @Param("glAccount") String glAccount,
            @Param("reconDate") Date reconDate,
            @Param("customSource") String customSource,
            @Param("sessionId") Long sessionId
    );

    @Query("""
       SELECT g FROM GLBalance g
       WHERE g.glAccount = :glAccount
       AND g.sourceType = :sourceType
       AND LOWER(REPLACE(g.customSource, ' ', '')) = LOWER(REPLACE(:customSource, ' ', ''))
       ORDER BY g.reconDate DESC
       """)
    List<GLBalance> findByGlAccountAndSourceTypeAndNormalizedCustomSource(
            @Param("glAccount") String glAccount,
            @Param("sourceType") SourceType sourceType,
            @Param("customSource") String customSource
    );

    @Query("""
       SELECT g FROM GLBalance g
       WHERE g.glAccount = :glAccount
       AND DATE(g.reconDate) = DATE(:reconDate)
       AND g.sourceType = :sourceType
       AND g.session IS NULL
       AND LOWER(REPLACE(g.customSource, ' ', '')) = LOWER(REPLACE(:customSource, ' ', ''))
       """)
    Optional<GLBalance> findByGlAccountAndReconDateAndSourceTypeAndNormalizedCustomSourceAndSessionIsNull(
            @Param("glAccount") String glAccount,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType,
            @Param("customSource") String customSource
    );

    @Query("""
       SELECT g FROM GLBalance g
       WHERE g.glAccount = :glAccount
       AND DATE(g.reconDate) = DATE(:reconDate)
       AND g.sourceType = :sourceType
       AND g.session = :session
       AND LOWER(REPLACE(g.customSource, ' ', '')) = LOWER(REPLACE(:customSource, ' ', ''))
       """)
    Optional<GLBalance> findByGlAccountAndReconDateAndSourceTypeAndNormalizedCustomSourceAndSession(
            @Param("glAccount") String glAccount,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType,
            @Param("customSource") String customSource,
            @Param("session") ModuleSession session
    );

    Optional<GLBalance>findByGlAccountAndReconDateAndSourceTypeAndSession(String glAccount, Date reconDate, SourceType sourceType, ModuleSession session);

    List<GLBalance> findAllByGlMaintenance_IdAndReconDateAndSourceType(Long glMaintenanceId, Date reconDate, SourceType sourceType);

    List<GLBalance> findAllByGlMaintenance_IdAndReconDateAndSourceTypeAndSession_Id(Long glMaintenanceId, Date reconDate, SourceType sourceType, Long sessionId);

    @Query("SELECT DISTINCT g.branchCode, g.currency FROM GLBalance g " +
            "WHERE g.glMaintenance.id = :glMaintenanceId " +
            "AND g.sourceType = :sourceType " +
            "AND g.reconDate < :reconDate " +
            "AND g.branchCode IS NOT NULL " +
            "AND g.currency IS NOT NULL")
    List<Object[]> findDistinctBranchCodesAndCurrenciesByGlMaintenance_IdAndSourceTypeAndReconDateLessThan(@Param("glMaintenanceId") Long glMaintenanceId, @Param("sourceType") SourceType sourceType, @Param("reconDate") Date reconDate);

    Optional<GLBalance> findTopByGlMaintenance_IdAndSourceTypeAndBranchCodeAndCurrency_IdAndReconDateLessThanOrderByReconDateDesc(Long glMaintenanceId, SourceType sourceType, String branchCode, Long currencyId, Date reconDate);

    Optional<GLBalance> findByGlMaintenance_IdAndReconDateAndSourceTypeAndBranchCodeAndCurrency_IdAndSession_Id(Long glMaintenanceId, Date reconDate, SourceType sourceType, String branchCode, Long currencyId, Long sessionId);

    Optional<GLBalance> findByGlMaintenance_IdAndReconDateAndSourceTypeAndBranchCodeAndCurrency_IdAndSessionIsNull(Long glMaintenanceId, Date reconDate, SourceType sourceType, String branchCode, Long currencyId);


}
