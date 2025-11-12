package co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.repositories;

import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.models.ScheduleConfig;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface ScheduleConfigRepository extends JpaRepository<ScheduleConfig, Long> {
    Optional<ScheduleConfig> findByHandlerKey(String handlerKey);
    @Query("SELECT s FROM ScheduleConfig s WHERE s.enabled = true")
    List<ScheduleConfig> findAllEnabled();
    @Query("SELECT s FROM ScheduleConfig s WHERE s.enabled = true")
    Page<ScheduleConfig> findAllEnabled(Pageable pageable);
    List<ScheduleConfig> findBySourceLocationId(Long sourceLocationId);
    boolean existsByHandlerKey(String handlerKey);
    @Query("""
        SELECT s FROM ScheduleConfig s 
        WHERE (:query IS NULL OR 
               LOWER(s.handlerKey) LIKE LOWER(CONCAT('%', :query, '%')) OR 
               LOWER(s.sourceLocation.hostname) LIKE LOWER(CONCAT('%', :query, '%')))
          AND (:enabled IS NULL OR s.enabled = :enabled)
        """)
    Page<ScheduleConfig> search(
            @Param("query") String query,
            @Param("enabled") Boolean enabled,
            Pageable pageable);

    default Page<ScheduleConfig> findByHandlerKeyContains(String contains, Pageable pageable) {
        return search(contains, null, pageable);
    }

    @Query("""
    SELECT s FROM ScheduleConfig s
    JOIN FETCH s.sourceLocation sl
    JOIN FETCH sl.reconFileConfig
    WHERE s.id = :id
    """)
    Optional<ScheduleConfig> findByIdWithSourceLocation(@Param("id") Long id);

    @Query("""
    SELECT s FROM ScheduleConfig s
    JOIN FETCH s.sourceLocation sl
    JOIN FETCH sl.reconFileConfig rfc
    WHERE s.enabled = true
    """)
    List<ScheduleConfig> findAllEnabledWithSourceLocation();
}