package co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.dto;

import lombok.Data;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig.Frequency;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig.ScheduleType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;


@Data
public class SchedulerConfigDTO {

    private Long id;
    private Long sourceLocationId;

    private ScheduleType scheduleType;
    private String inputTime;
    private Frequency frequency;
    private String customRegex;
    private boolean enabled;

    private String fileName;
    private String glMaintenanceName;
}