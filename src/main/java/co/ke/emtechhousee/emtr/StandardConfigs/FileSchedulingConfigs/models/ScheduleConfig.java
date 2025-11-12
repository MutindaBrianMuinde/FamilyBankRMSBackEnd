package co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.models;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "schedule_config")
@Data
public class ScheduleConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_location_id", nullable = false)
    private SourceLocation sourceLocation;
    private String handlerKey;

    @Enumerated(EnumType.STRING)
    private PullMode pullMode;

    @Enumerated(EnumType.STRING)
    private TargetType targetType;

    private String dailyPullTime;
    private String cronExpression;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "sessions_schedules",
            joinColumns = @JoinColumn(name = "schedule_config_id")
    )
    private List<SessionConfigs> sessions = new ArrayList<>();

    private boolean enabled = true;

    @CreationTimestamp
    private LocalDateTime createdAt;
    @UpdateTimestamp
    private LocalDateTime updatedAt;

    @Data
    @Embeddable
    public static class SessionConfigs {
        @Column(name = "session_name", nullable = false)  private String name;
        @Column(name = "session_time", nullable = false)  private String time;
    }

    public enum PullMode { DAILY, SESSION, HYBRID}
    public enum TargetType {FILE, FOLDER}
}
