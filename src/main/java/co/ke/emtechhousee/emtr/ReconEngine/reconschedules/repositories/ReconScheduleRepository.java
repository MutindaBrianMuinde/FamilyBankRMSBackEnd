package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.RunOutcome;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.ScheduleStatus;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models.ReconSchedule;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ReconScheduleRepository extends JpaRepository<ReconSchedule, Long> {


    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select s from ReconSchedule s where s.status = :status and s.nextRunAt <= :now order by s.nextRunAt asc")
    List<ReconSchedule> findDue(@Param("status") ScheduleStatus status,
                                @Param("now") LocalDateTime now,
                                Pageable pageable);

    Page<ReconSchedule> findByModuleType_Id(Long moduleTypeId, Pageable pageable);

    @Modifying
    @Query("update ReconSchedule s set s.lastRunOutcome = :outcome where s.id = :id")
    void updateLastRunOutcome(@Param("id") Long id, @Param("outcome") RunOutcome outcome);
}