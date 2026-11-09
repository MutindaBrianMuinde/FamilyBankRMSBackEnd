package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.RunOutcome;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models.ScheduleRun;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ScheduleRunRepository extends JpaRepository<ScheduleRun, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select r from ScheduleRun r where r.nextRetryAt is not null and r.nextRetryAt <= :now order by r.nextRetryAt asc")
    List<ScheduleRun> findRetryDue(@Param("now") LocalDateTime now, Pageable pageable);

    List<ScheduleRun> findByNodeIdAndOutcome(String nodeId, RunOutcome outcome);

    boolean existsBySchedule_IdAndOutcome(Long scheduleId, RunOutcome outcome);

    Page<ScheduleRun> findBySchedule_IdOrderByScheduledForDescAttemptDesc(Long scheduleId, Pageable pageable);

    @Query("select max(r.attempt) from ScheduleRun r where r.schedule.id = :scheduleId and r.scheduledFor = :slot")
    Integer findMaxAttempt(@Param("scheduleId") Long scheduleId, @Param("slot") LocalDateTime slot);

    @Modifying
    @Query("delete from ScheduleRun r where r.schedule.id = :scheduleId")
    void deleteByScheduleId(@Param("scheduleId") Long scheduleId);
}