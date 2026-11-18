package co.ke.emtechhousee.emtr.Utils.GLBalances.Repo;

 import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
 import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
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

    @Query("""
        SELECT g FROM GLBalance g
        WHERE g.manuallyInserted = true
          AND g.approvalStatus = :approvalStatus
          AND (:moduleTypeId IS NULL OR g.moduleType.id = :moduleTypeId)
          AND (
                :search IS NULL
                OR LOWER(g.glAccount) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
                OR LOWER(g.glMaintenance.glName) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
                OR LOWER(g.moduleType.moduleName) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
              )
        """)
    Page<GLBalance> findByManuallyInsertedTrueAndApprovalStatusFiltered(
            @Param("approvalStatus") GLBalance.ApprovalStatus approvalStatus,
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("search") String search,
            Pageable pageable
    );

    Optional<GLBalance> findByIdAndManuallyInsertedTrue(Long id);

    Optional<GLBalance> findTopByGlMaintenance_IdAndSourceTypeAndReconDateLessThanOrderByReconDateDesc(Long glMaintenanceId, SourceType sourceType, Date before);

    Optional<GLBalance> findFirstByGlAccountAndSourceTypeAndFileConfig_Id(
            String glAccount,
            SourceType sourceType,
            Long fileConfigId
    );
    Optional<GLBalance> findTopByGlMaintenance_IdAndSourceTypeAndFileConfig_IdAndReconDateLessThanOrderByReconDateDesc(Long glMaintenanceId, SourceType sourceType, Long fileConfigId, Date reconDate);



    void deleteByGlMaintenance_IdAndReconDateGreaterThanEqual(Long glId, Date reconDate);
    void deleteByGlMaintenance_IdAndReconDateGreaterThanEqualAndSession_Id(Long glId, Date reconDate, Long sessionId);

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
      AND g.fileConfig.id = :fileConfigId
      AND LOWER(REPLACE(g.customSource, ' ', '')) = LOWER(REPLACE(:customSource, ' ', ''))
    ORDER BY g.reconDate DESC
    """)
    List<GLBalance> findByGlAccountAndSourceTypeAndNormalizedCustomSource(
            @Param("glAccount") String glAccount,
            @Param("sourceType") SourceType sourceType,
            @Param("customSource") String customSource,
            @Param("fileConfigId") Long fileConfigId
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


    List<GLBalance> findAllByGlMaintenance_IdAndReconDateAndSourceType(Long glMaintenanceId, Date reconDate, SourceType sourceType);

    List<GLBalance> findAllByGlMaintenance_IdAndReconDateAndSourceTypeAndSession_Id(Long glMaintenanceId, Date reconDate, SourceType sourceType, Long sessionId);



    @Query("""
        SELECT g FROM GLBalance g
        WHERE g.glMaintenance.id = :glMaintenanceId
        AND g.sourceType = :sourceType
        AND g.reconDate < :reconDate
        AND g.branch IS NOT NULL
        AND g.currency IS NOT NULL
        AND g.reconDate = (
            SELECT MAX(g2.reconDate) FROM GLBalance g2
            WHERE g2.glMaintenance.id = g.glMaintenance.id
            AND g2.sourceType = g.sourceType
            AND g2.branch.id = g.branch.id
            AND g2.currency.id = g.currency.id
            AND g2.reconDate < :reconDate
        )
        """)
    List<GLBalance> findMostRecentBalancePerBranchCurrencyBeforeDate(
            @Param("glMaintenanceId") Long glMaintenanceId,
            @Param("sourceType") SourceType sourceType,
            @Param("reconDate") Date reconDate);


    Optional<GLBalance> findByGlMaintenance_IdAndReconDateAndSourceTypeAndBranch_IdAndCurrency_IdAndSession_Id(Long glMaintenanceId, Date reconDate, SourceType sourceType, Long branchId, Long currencyId, Long sessionId);

    Optional<GLBalance> findByGlMaintenance_IdAndReconDateAndSourceTypeAndBranch_IdAndCurrency_IdAndSessionIsNull(Long glMaintenanceId, Date reconDate, SourceType sourceType, Long branchId, Long currencyId);
    Optional<GLBalance> findFirstByGlAccountAndSourceTypeAndBranchAndFileConfig_Id(
            String glAccount,
            SourceType sourceType,
            ReconBranches branch,
            Long fileConfigId
    );
    Optional<GLBalance> findFirstByGlAccountAndSourceTypeAndBranchAndCurrencyAndFileConfig_Id(
            String glAccount,
            SourceType sourceType,
            ReconBranches branch,
            Currency currency,
            Long fileConfigId
    );
    @Query("""
    SELECT g FROM GLBalance g
    WHERE g.glAccount = :glAccount
      AND g.sourceType = :sourceType
      AND g.branch = :branch
      AND g.fileConfig.id = :fileConfigId
      AND LOWER(REPLACE(g.customSource, ' ', '')) = LOWER(REPLACE(:customSource, ' ', ''))
    ORDER BY g.reconDate DESC
    """)
    List<GLBalance> findByGlAccountAndSourceTypeAndBranchAndNormalizedCustomSource(
            @Param("glAccount") String glAccount,
            @Param("sourceType") SourceType sourceType,
            @Param("branch") ReconBranches branch,
            @Param("customSource") String customSource,
            @Param("fileConfigId") Long fileConfigId
    );

    @Query("""
    SELECT g FROM GLBalance g
    WHERE g.glAccount = :glAccount
      AND g.sourceType = :sourceType
      AND g.branch = :branch
      AND g.currency = :currency
      AND g.fileConfig.id = :fileConfigId
      AND LOWER(REPLACE(g.customSource, ' ', '')) = LOWER(REPLACE(:customSource, ' ', ''))
    ORDER BY g.reconDate DESC
    """)
    List<GLBalance> findByGlAccountAndSourceTypeAndBranchAndCurrencyAndNormalizedCustomSource(
            @Param("glAccount") String glAccount,
            @Param("sourceType") SourceType sourceType,
            @Param("branch") ReconBranches branch,
            @Param("currency") Currency currency,
            @Param("customSource") String customSource,
            @Param("fileConfigId") Long fileConfigId
    );

}
