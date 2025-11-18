package co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.service;

import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.dtos.ScheduleConfigDto;
import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.event.ScheduleChangedEvent;
import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.models.ScheduleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.repositories.ScheduleConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class ScheduleConfigServiceImpl implements ScheduleConfigService {

    private final ScheduleConfigRepository scheduleRepo;
    private final SourceLocationRepository locationRepo;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public ScheduleConfig create(ScheduleConfigDto dto) {
        validateNew(dto);
        SourceLocation location = getLocation(dto.sourceLocationId());

        ScheduleConfig config = new ScheduleConfig();
        config.setSourceLocation(location);
        config.setHandlerKey(dto.handlerKey());
        config.setPullMode(dto.pullMode());
        config.setTargetType(dto.targetType());
        config.setDailyPullTime(normalizeTime(dto.dailyPullTime()));
        config.setCronExpression(dto.cronExpression() != null ? dto.cronExpression().trim() : null);
        config.setSessions(mapSessions(dto.sessions()));
        config.setEnabled(true);

        ScheduleConfig saved = scheduleRepo.save(config);

        ScheduleConfig eagerConfig = scheduleRepo.findByIdWithSourceLocation(saved.getId())
                .orElseThrow(() -> new RuntimeException("Failed to load config after save: " + saved.getId()));

        publishEvent(eagerConfig);
        log.info("Created schedule [handlerKey={} | id={}]", eagerConfig.getHandlerKey(), eagerConfig.getId());

        return eagerConfig;
    }

    @Override
    @Transactional
    public ScheduleConfig update(Long id, ScheduleConfigDto dto) {
        ScheduleConfig existing = findById(id);

        if (!existing.getHandlerKey().equals(dto.handlerKey())) {
            throw new IllegalArgumentException("handlerKey cannot be changed");
        }

        SourceLocation location = getLocation(dto.sourceLocationId());
        existing.setSourceLocation(location);
        existing.setPullMode(dto.pullMode());
        existing.setTargetType(dto.targetType());
        existing.setDailyPullTime(normalizeTime(dto.dailyPullTime()));
        existing.setCronExpression(dto.cronExpression() != null ? dto.cronExpression().trim() : null);
        existing.setSessions(mapSessions(dto.sessions()));

        ScheduleConfig updated = scheduleRepo.save(existing);

        ScheduleConfig eagerConfig = scheduleRepo.findByIdWithSourceLocation(updated.getId())
                .orElseThrow(() -> new RuntimeException("Failed to load updated config: " + updated.getId()));

        publishEvent(eagerConfig);
        log.info("Updated schedule [id={}]", id);
        return eagerConfig;
    }

    @Override
    @Transactional
    public ScheduleConfig setEnabled(Long id, boolean enabled) {
        ScheduleConfig config = findById(id);
        config.setEnabled(enabled);
        ScheduleConfig saved = scheduleRepo.save(config);

        ScheduleConfig eagerConfig = scheduleRepo.findByIdWithSourceLocation(saved.getId())
                .orElseThrow(() -> new RuntimeException("Failed to load config: " + saved.getId()));

        publishEvent(eagerConfig);
        log.info("{} schedule [id={}]", enabled ? "Enabled" : "Disabled", id);
        return eagerConfig;
    }

    @Override
    public Map<String, String> delete(Long id) {
        setEnabled(id, false);
        return null;
    }

    @Override
    public ScheduleConfig findById(Long id) {
        return scheduleRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found: " + id));
    }

    @Override
    public ScheduleConfig findByHandlerKey(String handlerKey) {
        return scheduleRepo.findByHandlerKey(handlerKey)
                .orElseThrow(() -> new ResourceNotFoundException("No schedule for handlerKey: " + handlerKey));
    }

    @Override
    public List<ScheduleConfig> findAllEnabled() {
        return scheduleRepo.findAllEnabled();
    }

    @Override
    public List<ScheduleConfig> findBySourceLocationId(Long sourceLocationId) {
        return scheduleRepo.findBySourceLocationId(sourceLocationId);
    }

    @Override
    public Page<ScheduleConfig> findAllEnabled(Pageable pageable) {
        return scheduleRepo.findAllEnabled(pageable);
    }

    @Override
    public Page<ScheduleConfig> search(String query, Boolean enabled, Pageable pageable) {
        return scheduleRepo.search(query, enabled, pageable);
    }

    @Override
    public List<ScheduleConfig> findAllEnabledWithSourceLocation() {
        return scheduleRepo.findAllEnabledWithSourceLocation();
    }

    private void validateNew(ScheduleConfigDto dto) {
        if (scheduleRepo.existsByHandlerKey(dto.handlerKey())) {
            throw new DuplicateKeyException("handlerKey already exists: " + dto.handlerKey());
        }

        if (dto.cronExpression() != null && !dto.cronExpression().isBlank()) {
            if (dto.dailyPullTime() != null || (dto.sessions() != null && !dto.sessions().isEmpty())) {
                log.warn("cronExpression overrides dailyPullTime/sessions for handlerKey={}", dto.handlerKey());
            }
        } else {
            if (dto.pullMode() == ScheduleConfig.PullMode.DAILY && dto.dailyPullTime() == null) {
                throw new IllegalArgumentException("dailyPullTime required for DAILY_ONLY");
            }
            if (dto.pullMode() == ScheduleConfig.PullMode.SESSION && (dto.sessions() == null || dto.sessions().isEmpty())) {
                throw new IllegalArgumentException("sessions required for SESSION_ONLY");
            }
            if (dto.pullMode() == ScheduleConfig.PullMode.HYBRID) {
                if (dto.dailyPullTime() == null && (dto.sessions() == null || dto.sessions().isEmpty())) {
                    throw new IllegalArgumentException("dailyPullTime or sessions required for HYBRID");
                }
            }
        }
    }

    private SourceLocation getLocation(Long id) {
        return locationRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SourceLocation not found: " + id));
    }

    private String normalizeTime(String time) {
        if (time == null || time.isBlank()) return null;
        return time.trim();
    }

    private List<ScheduleConfig.SessionConfigs> mapSessions(List<ScheduleConfigDto.SessionDto> dtos) {
        if (dtos == null || dtos.isEmpty()) return List.of();
        return dtos.stream()
                .map(dto -> {
                    ScheduleConfig.SessionConfigs s = new ScheduleConfig.SessionConfigs();
                    s.setName(dto.name());
                    s.setTime(dto.time());
                    return s;
                })
                .collect(Collectors.toList());
    }

    private void publishEvent(ScheduleConfig config) {
        eventPublisher.publishEvent(new ScheduleChangedEvent(config));
    }
}