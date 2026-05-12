package co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.mapper;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.dto.SchedulerConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;

public class SchedulerConfigMapper {

    public static SchedulerConfig toEntity(SchedulerConfigDTO dto) {

        SchedulerConfig config = new SchedulerConfig();

        config.setId(dto.getId());

        SourceLocation sourceLocation = new SourceLocation();
        sourceLocation.setId(dto.getSourceLocationId());

        config.setSourceLocation(sourceLocation);
        config.setScheduleType(dto.getScheduleType());
        config.setInputTime(dto.getInputTime());
        config.setFrequency(dto.getFrequency());
        config.setCustomRegex(dto.getCustomRegex());
        config.setEnabled(dto.isEnabled());

        return config;
    }

    public static SchedulerConfigDTO toDTO(SchedulerConfig entity) {

        SchedulerConfigDTO dto = new SchedulerConfigDTO();

        dto.setId(entity.getId());
        dto.setSourceLocationId(entity.getSourceLocation().getId());
        dto.setScheduleType(entity.getScheduleType());
        dto.setInputTime(entity.getInputTime());
        dto.setFrequency(entity.getFrequency());
        dto.setCustomRegex(entity.getCustomRegex());
        dto.setEnabled(entity.isEnabled());

        if (entity.getSourceLocation() != null &&
            entity.getSourceLocation().getReconFileConfig() != null) {

            FileConfig fileConfig = entity.getSourceLocation().getReconFileConfig();

            dto.setFileName(fileConfig.getFileName());

            
            if (fileConfig.getGlMaintenance() != null) {
                dto.setGlMaintenanceName(
                    fileConfig.getGlMaintenance().getGlName()
                );
            }
        }

        return dto;
    }
}