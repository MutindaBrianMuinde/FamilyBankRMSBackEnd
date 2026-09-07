package co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.repository;

import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
public interface SchedulerConfigRepository extends JpaRepository<SchedulerConfig, Long> {

    @Query("SELECT s FROM SchedulerConfig s WHERE s.enabled = true")
    List<SchedulerConfig> findByEnabled(boolean enabled);

    Page<SchedulerConfig> findBySourceLocationId(Long sourceLocationId, Pageable pageable);


    @Query("""
        SELECT DISTINCT s
        FROM SchedulerConfig s
        LEFT JOIN s.sourceLocation sl
        LEFT JOIN sl.reconFileConfig fc
        LEFT JOIN fc.glMaintenance gm
        WHERE
            LOWER(CAST(s.scheduleType AS string)) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(CAST(s.frequency AS string)) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(s.inputTime) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(s.customRegex) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(s.cronExpression) LIKE LOWER(CONCAT('%', :search, '%'))
            OR CAST(s.id AS string) LIKE CONCAT('%', :search, '%')

            OR LOWER(CAST(sl.sourceType AS string)) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(sl.localPath) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(sl.remotePath) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(sl.hostname) LIKE LOWER(CONCAT('%', :search, '%'))

            OR LOWER(fc.fileName) LIKE LOWER(CONCAT('%', :search, '%'))

            OR LOWER(gm.glName) LIKE LOWER(CONCAT('%', :search, '%'))
    """)
    Page<SchedulerConfig> search(@Param("search") String search, Pageable pageable);

    @Query("""
        SELECT s
        FROM SchedulerConfig s
        WHERE s.sourceLocation.id = :sourceLocationId
        AND (
            LOWER(CAST(s.scheduleType AS string)) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(CAST(s.frequency AS string)) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(s.inputTime) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(s.customRegex) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(s.cronExpression) LIKE LOWER(CONCAT('%', :search, '%'))
            OR CAST(s.id AS string) LIKE CONCAT('%', :search, '%')
        )
    """)
    Page<SchedulerConfig> searchBySourceLocationId(
            @Param("sourceLocationId") Long sourceLocationId, @Param("search") String search, Pageable pageable
    );
}