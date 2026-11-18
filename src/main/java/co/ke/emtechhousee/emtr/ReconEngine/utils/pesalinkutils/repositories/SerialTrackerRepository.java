package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.models.SerialTracker;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface SerialTrackerRepository extends JpaRepository<SerialTracker, Long> {

    @Query("""
            SELECT b FROM SerialTracker b
            WHERE b.moduleType             = :moduleType
              AND b.session.sessionOrder   = :sessionOrder
              AND b.reconDate              = :reconDate
            """)
    Optional<SerialTracker> findByModuleTypeAndSessionOrderAndReconDate(@Param("moduleType")ModuleType moduleType, @Param("sessionOrder")int sessionOrder, @Param("reconDate")Date reconDate);


    @Query("""
            SELECT b FROM SerialTracker b
            WHERE b.moduleType  = :moduleType
              AND b.reconDate = (
                SELECT MAX(b2.reconDate) FROM SerialTracker b2
                WHERE b2.moduleType = :moduleType
                  AND b2.reconDate < :reconDate
              )
            ORDER BY b.session.sessionOrder DESC
            """)
    List<SerialTracker> findLastSessionOfMostRecentPreviousDate(@Param("moduleType")ModuleType moduleType, @Param("reconDate")Date reconDate);

    default Optional<SerialTracker> findPreviousDateLastBoundary(ModuleType moduleType, Date reconDate) {
        return findLastSessionOfMostRecentPreviousDate(moduleType, reconDate)
                .stream()
                .findFirst();
    }

    void deleteByModuleType_IdAndReconDateGreaterThanEqual(Long moduleTypeId, Date reconDate);

    void deleteByModuleType_IdAndReconDateGreaterThanEqualAndSession_Id(
            Long moduleTypeId, Date reconDate, Long sessionId);
}
