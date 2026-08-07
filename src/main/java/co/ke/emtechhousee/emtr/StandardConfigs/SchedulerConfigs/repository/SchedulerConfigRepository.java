package co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig;

import java.util.List;

@Repository
public interface SchedulerConfigRepository extends JpaRepository<SchedulerConfig, Long> {
    @Query("SELECT s FROM SchedulerConfig s WHERE s.enabled = true")
    List<SchedulerConfig> findByEnabled(boolean enabled);

    List<SchedulerConfig> findBySourceLocationId(Long sourceLocationId);
}