package co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.services;

import co.ke.emtechhousee.emtr.Auth.Otp.OtpService;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.dto.SchedulerConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.mapper.SchedulerConfigMapper;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig.Frequency;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.repository.SchedulerConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SchedulerConfigService {

    private final SchedulerConfigRepository schedulerConfigRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final UserService userService;
    private final AuditTrailProvider audit;

    @Transactional
    public SchedulerConfigDTO createSchedulerConfig(SchedulerConfigDTO dto) {

        SchedulerConfig config = SchedulerConfigMapper.toEntity(dto);

        validateScheduleType(config);

        config.setCronExpression(generateCron(
                config.getInputTime(),
                config.getFrequency(),
                config.getCustomRegex()
        ));

        config.setCreatedBy(userService.getFullNameOrEmail());

        SchedulerConfig saved = schedulerConfigRepository.save(config);

        return SchedulerConfigMapper.toDTO(saved);
    }

    public SchedulerConfigDTO getSchedulerConfigById(Long id) {

        SchedulerConfig config = schedulerConfigRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Scheduler config not found: " + id));

        return SchedulerConfigMapper.toDTO(config);
    }

    
    public Page<SchedulerConfigDTO> getAllSchedulerConfigs(Pageable pageable) {

        return schedulerConfigRepository.findAll(pageable)
                .map(SchedulerConfigMapper::toDTO);
    }

    public Page<SchedulerConfigDTO> searchSchedulerConfigs(String search, Pageable pageable) {

        return schedulerConfigRepository.search(search, pageable)
            .map(SchedulerConfigMapper::toDTO);
    }

    

    public Page<SchedulerConfigDTO> getSchedulerConfigsBySourceId(Long sourceLocationId, Pageable pageable) {

        return schedulerConfigRepository.findBySourceLocationId(sourceLocationId, pageable)
                .map(SchedulerConfigMapper::toDTO);
    }

    public Page<SchedulerConfigDTO> searchSchedulerConfigsBySourceId(Long sourceLocationId, String search, Pageable pageable) {

        return schedulerConfigRepository.searchBySourceLocationId(sourceLocationId, search, pageable)
                .map(SchedulerConfigMapper::toDTO);
    }

    @Transactional
    public SchedulerConfigDTO updateSchedulerConfig(Long id, SchedulerConfigDTO dto) {

        SchedulerConfig existing = schedulerConfigRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Scheduler config not found: " + id));

        SchedulerConfig updatedConfig = SchedulerConfigMapper.toEntity(dto);

        validateScheduleType(updatedConfig);

        existing.setScheduleType(updatedConfig.getScheduleType());
        existing.setInputTime(updatedConfig.getInputTime());
        existing.setFrequency(updatedConfig.getFrequency());
        existing.setEnabled(updatedConfig.isEnabled());
        existing.setCustomRegex(updatedConfig.getCustomRegex());
        existing.setSourceLocation(updatedConfig.getSourceLocation());

        existing.setUpdatedBy(userService.getFullNameOrEmail());

        existing.setCronExpression(generateCron(
                updatedConfig.getInputTime(),
                updatedConfig.getFrequency(),
                updatedConfig.getCustomRegex()
        ));

        SchedulerConfig saved = schedulerConfigRepository.save(existing);

        return SchedulerConfigMapper.toDTO(saved);
    }

    public void deleteSchedulerConfig(Long id) {

        SchedulerConfig config = schedulerConfigRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Scheduler config not found: " + id));

        schedulerConfigRepository.delete(config);
    }

    private void validateScheduleType(SchedulerConfig config) {

        SourceLocation source = sourceLocationRepository.findById(config.getSourceLocation().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Source location not found"));

        if (!config.getScheduleType().name().equals(source.getSourceType().name())) {
            throw new ResourceValidationException(
                    "Schedule type must match source type: " + source.getSourceType()
            );
        }
    }

    public String generateCron(String inputTime, Frequency frequency, String customRegex) {

        if (inputTime == null || !inputTime.matches("\\d{2}:\\d{2}")) {
            throw new ResourceValidationException("Invalid input time format; use HH:mm");
        }

        String[] timeParts = inputTime.split(":");

        int hour = Integer.parseInt(timeParts[0]);
        int minute = Integer.parseInt(timeParts[1]);

        return switch (frequency) {

            case DAILY -> String.format("0 %d %d * * ?", minute, hour);

            case WEEKLY -> String.format("0 %d %d ? * MON", minute, hour);

            case MONTHLY -> String.format("0 %d %d 1 * ?", minute, hour);

            case HOURLY -> String.format("0 %d * ? * *", minute);

            case CUSTOM -> String.format(customRegex);
        };
    }
}