package co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.services;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig.Frequency;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.repository.SchedulerConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.List;
import java.util.Optional;
import static co.ke.emtechhousee.emtr.AuthenticationModule.Security.UserRequestContext.getCurrentUser;


@Service
@RequiredArgsConstructor
public class SchedulerConfigService {
    private final SchedulerConfigRepository schedulerConfigRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final UserRepository userRepo;
    private final AuditTrailProvider audit;


    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    @Transactional
    public SchedulerConfig createSchedulerConfig(SchedulerConfig config) {
        validateScheduleType(config);
        config.setCronExpression(generateCron(config.getInputTime(), config.getFrequency(), config.getCustomRegex()));
        config.setCreatedBy(getFullNameOrEmail());
        return schedulerConfigRepository.save(config);
    }

    public SchedulerConfig getSchedulerConfigById(Long id) {
        return schedulerConfigRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Scheduler config not found: " + id));
    }

    public List<SchedulerConfig> getAllSchedulerConfigs() {
        return schedulerConfigRepository.findAll();
    }

    public List<SchedulerConfig> getSchedulerConfigsBySourceId(Long sourceLocationId) {
        return schedulerConfigRepository.findBySourceLocationId(sourceLocationId);
    }

    @Transactional
    public SchedulerConfig updateSchedulerConfig(Long id, SchedulerConfig updatedConfig) {
        SchedulerConfig existing = getSchedulerConfigById(id);
        validateScheduleType(updatedConfig);
        // Update fields
        existing.setScheduleType(updatedConfig.getScheduleType());
        existing.setInputTime(updatedConfig.getInputTime());
        existing.setFrequency(updatedConfig.getFrequency());
        existing.setEnabled(updatedConfig.isEnabled());
        existing.setUpdatedBy(getFullNameOrEmail());
        // Regenerate cron
        existing.setCronExpression(generateCron(updatedConfig.getInputTime(), updatedConfig.getFrequency(),updatedConfig.getCustomRegex()));
        return schedulerConfigRepository.save(existing);
    }

    public void deleteSchedulerConfig(Long id) {
        SchedulerConfig config = getSchedulerConfigById(id);
        schedulerConfigRepository.delete(config);
    }

    private void validateScheduleType(SchedulerConfig config) {
        SourceLocation source = sourceLocationRepository.findById(config.getSourceLocation().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Source location not found"));
        if (!config.getScheduleType().name().equals(source.getSourceType().name())) {
            throw new ResourceValidationException("Schedule type must match source type: " + source.getSourceType());
        }
    }


    public String generateCron(String inputTime, Frequency frequency,String customRegex) {
        if (inputTime == null || !inputTime.matches("\\d{2}:\\d{2}")) {
            throw new ResourceValidationException("Invalid input time format; use HH:mm");
        }

        String[] timeParts = inputTime.split(":");
        int hour = Integer.parseInt(timeParts[0]);
        int minute = Integer.parseInt(timeParts[1]);

        return switch (frequency) {
            case DAILY -> String.format("0 %d %d * * ?", minute, hour);

            case WEEKLY -> String.format("0 %d %d ? * MON", minute, hour); // example: every Monday

            case MONTHLY -> String.format("0 %d %d 1 * ?", minute, hour);

            case HOURLY -> String.format("0 %d * ? * *", minute);

            case  CUSTOM -> String.format(customRegex);

        };
    }

}