package co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.service;

import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.dtos.ScheduleConfigDto;
import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.models.ScheduleConfig;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Map;

public interface ScheduleConfigService {

    ScheduleConfig create(ScheduleConfigDto dto);
    ScheduleConfig update(Long id, ScheduleConfigDto dto);
    ScheduleConfig setEnabled(Long id, boolean enabled);
    Map<String, String> delete(Long id);
    ScheduleConfig findById(Long id);
    ScheduleConfig findByHandlerKey(String handlerKey);
    List<ScheduleConfig> findAllEnabled();
    List<ScheduleConfig> findBySourceLocationId(Long sourceLocationId);
    Page<ScheduleConfig> findAllEnabled(Pageable pageable);
    Page<ScheduleConfig> search(String query, Boolean enabled, Pageable pageable);
    List<ScheduleConfig> findAllEnabledWithSourceLocation();
}