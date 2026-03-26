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

    Optional<GLBalance> findFirstByGlAccountAndSourceType(String glAccount, SourceType sourceType);

    @Modifying
    @Query("DELETE FROM GLBalance g WHERE g.glAccount = :glAccount AND DATE(g.reconDate) >= DATE(:reconDate)")
    void deleteByGlAccountAndReconDate(String glAccount, java.util.Date reconDate);

    void deleteByGlMaintenance_IdAndReconDate(Long glId,Date reconDate);

    Optional<GLBalance> findByGlAccountAndReconDateAndSourceType(String glAccount, Date reconDate, SourceType sourceType);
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

    @Query("""
        SELECT g FROM GLBalance g
        WHERE g.moduleType              = :moduleType
          AND g.reconDate               = :reconDate
          AND g.session.sessionOrder    = :sessionOrder
          AND g.sourceType              = :sourceType
        """)
    Optional<GLBalance> findByModuleTypeAndReconDateAndSessionOrderAndSourceType(
            @Param("moduleType")   ModuleType   moduleType,
            @Param("reconDate")    Date         reconDate,
            @Param("sessionOrder") int          sessionOrder,
            @Param("sourceType")   SourceType   sourceType);


    @Query("""
        SELECT g FROM GLBalance g
        WHERE g.moduleType  = :moduleType
          AND g.reconDate   < :reconDate
          AND g.sourceType  = :sourceType
          AND g.closingBalance IS NOT NULL
        ORDER BY g.reconDate DESC, g.session.sessionOrder DESC
        """)
    List<GLBalance> findMostRecentClosingBalBeforeDate(
            @Param("moduleType") ModuleType moduleType,
            @Param("reconDate")  Date       reconDate,
            @Param("sourceType") SourceType sourceType);


    default Optional<GLBalance> findMostRecentClosingBalanceBeforeDate(ModuleType moduleType, Date reconDate, SourceType sourceType) {
        return findMostRecentClosingBalBeforeDate(moduleType, reconDate, sourceType)
                .stream()
                .findFirst();
    }

    @Query("""
            SELECT g FROM GLBalance g
            WHERE g.moduleType = :moduleType
              AND g.session    = :session
              AND g.sourceType = :sourceType
            ORDER BY g.reconDate DESC
            """)
    List<GLBalance> findLatestByModuleTypeAndSessionAndSourceType(
            @Param("moduleType") ModuleType moduleType,
            @Param("session")     ModuleSession session,
            @Param("sourceType")  SourceType    sourceType);

    default Optional<GLBalance> findPreviousClosingBalance(
            ModuleType moduleType,
            ModuleSession session,
            SourceType sourceType) {
        return findLatestByModuleTypeAndSessionAndSourceType(moduleType, session, sourceType)
                .stream()
                .findFirst();
    }


}
