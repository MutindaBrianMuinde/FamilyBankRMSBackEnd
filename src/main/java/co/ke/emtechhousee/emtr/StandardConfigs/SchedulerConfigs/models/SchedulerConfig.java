package co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;

import java.time.LocalDateTime;

@Entity
@Table(name = "scheduler_configs")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SchedulerConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "source_location_id", nullable = false)
    private SourceLocation sourceLocation;

    @Enumerated(EnumType.STRING)
    @Column(name = "schedule_type", nullable = false)
    private ScheduleType scheduleType;  // API, SFTP, DB

    @Column(name = "cron_expression", nullable = false)
    private String cronExpression;

    @Column(name = "input_time")
    private String inputTime;  // e.g., "08:00"

    @Enumerated(EnumType.STRING)
    @Column(name = "frequency")
    private Frequency frequency = Frequency.DAILY;

    private String customRegex;

    @Column(name = "enabled")
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public enum ScheduleType {
        API, 
        SFTP,
        LOCAL, 
        DATABASE, 
        EMAIL
    }

    public enum FileType {
        API, 
        SFTP,
        LOCAL, 
        DATABASE, 
        EMAIL
    }

    public enum Frequency {
        DAILY, 
        WEEKLY, 
        MONTHLY,
        HOURLY,
        CUSTOM
    }
}


